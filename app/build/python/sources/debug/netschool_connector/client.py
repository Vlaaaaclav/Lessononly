from __future__ import annotations

import asyncio
import base64
import binascii
import concurrent.futures
import json
import logging
import ssl
import threading
import time
from datetime import date
from typing import Any

import httpx

from netschoolpy import NetSchool
from netschoolpy.exceptions import LoginError, ServerUnavailable

_AUTH_LOGGER = logging.getLogger("NetSchoolAuth")
_SAFE_401_RESPONSE_HEADERS = (
    "content-length",
    "content-type",
    "date",
    "server",
    "www-authenticate",
    "x-correlation-id",
    "x-node",
    "x-request-id",
)


class _VerifiedESIANetSchool(NetSchool):
    @staticmethod
    def _create_esia_ssl_context() -> ssl.SSLContext:
        # Password-based ESIA login must validate the server certificate.
        return ssl.create_default_context()


def _cookie_names(cookie_header: str) -> list[str]:
    return sorted({
        part.strip().partition("=")[0]
        for part in cookie_header.split(";")
        if part.strip() and "=" in part
    })


def _token_metadata(token: str | None) -> dict[str, Any]:
    metadata: dict[str, Any] = {
        "present": bool(token),
        "length": len(token) if token else 0,
        "format": "opaque",
        "issued_at_epoch": None,
        "expires_at_epoch": None,
        "seconds_until_expiry": None,
    }
    if not token:
        return metadata

    segments = token.split(".")
    if len(segments) != 3:
        return metadata
    try:
        payload = base64.urlsafe_b64decode(
            segments[1] + "=" * (-len(segments[1]) % 4),
        )
        claims = json.loads(payload)
    except (ValueError, UnicodeDecodeError, binascii.Error):
        return metadata
    if not isinstance(claims, dict):
        return metadata

    metadata["format"] = "jwt"
    issued_at = claims.get("iat")
    expires_at = claims.get("exp")
    if isinstance(issued_at, (int, float)) and not isinstance(issued_at, bool):
        metadata["issued_at_epoch"] = int(issued_at)
    if isinstance(expires_at, (int, float)) and not isinstance(expires_at, bool):
        metadata["expires_at_epoch"] = int(expires_at)
        metadata["seconds_until_expiry"] = int(expires_at - time.time())
    return metadata


def _cookie_jar_metadata(client: NetSchool) -> list[dict[str, Any]]:
    return [
        {
            "name": cookie.name,
            "expires_epoch": cookie.expires,
            "domain": cookie.domain or None,
            "path": cookie.path,
        }
        for cookie in client._http.client.cookies.jar
    ]


def _copy_cookies(cookies: httpx.Cookies) -> httpx.Cookies:
    copied = httpx.Cookies()
    for cookie in cookies.jar:
        copied.jar.set_cookie(cookie)
    return copied


def _set_cookie_metadata(response: httpx.Response) -> list[dict[str, Any]]:
    result = []
    for header in response.headers.get_list("set-cookie"):
        parts = [part.strip() for part in header.split(";")]
        name = parts[0].partition("=")[0] if parts else ""
        attributes: dict[str, str | bool] = {}
        for part in parts[1:]:
            key, separator, value = part.partition("=")
            key = key.strip().lower()
            if key in {"expires", "max-age", "domain", "path", "samesite"}:
                attributes[key] = value.strip() if separator else True
            elif key in {"secure", "httponly"}:
                attributes[key] = True
        result.append({"name": name, "attributes": attributes})
    return result


class NetSchoolConnector:
    def __init__(self) -> None:
        self.client: NetSchool | None = None
        self.region_url: str | None = None
        self.account_id: str | None = None
        self.auth_status = "pending"
        self.qr_payload: str | None = None
        self.auth_error: str | None = None
        self.mfa_prompt: dict[str, Any] | None = None
        self._mfa_future: asyncio.Future[str] | None = None
        self._auth_thread: threading.Thread | None = None
        self._lock = threading.Lock()
        self._loop: asyncio.AbstractEventLoop | None = None
        self._loop_thread: threading.Thread | None = None
        self._loop_lock = threading.Lock()
        self._auth_future: concurrent.futures.Future[Any] | None = None
        self._cancel_auth_requested = False

    def initialize(self, region_url: str) -> dict[str, Any]:
        if self.region_url != region_url or self.client is None:
            self._run_async(self._initialize(region_url))
        return {"status": "ready", "region_url": region_url}

    async def _initialize(self, region_url: str) -> None:
        if self.client is not None:
            await self.client._http.close()
        self.client = NetSchool(region_url)
        self.region_url = region_url

    def restore_session(self, session_data: str, region_url: str) -> dict[str, str]:
        if (
            self.region_url == region_url
            and self.client is not None
            and self.auth_status == "completed"
        ):
            return {"status": "completed"}
        if self.region_url != region_url or self.client is None:
            self._run_async(self._initialize(region_url))
        if self.client is None:
            raise RuntimeError("NetSchool client initialization failed")
        client = self.client
        try:
            self._run_async(client.import_session(session_data))
        except Exception as exc:
            from netschoolpy.exceptions import SessionExpired

            if isinstance(exc, SessionExpired):
                self._run_async(self._initialize(region_url))
                with self._lock:
                    self.auth_status = "pending"
                    self.qr_payload = None
                return {"status": "expired"}
            raise
        with self._lock:
            self.auth_status = "completed"
            self.auth_error = None
        return {"status": "completed"}

    def export_session(self) -> str:
        client = self.client
        if client is None or self.auth_status != "completed":
            raise RuntimeError("NetSchool session is unavailable")
        return client.export_session()

    def login_with_cookies(self, cookies: str) -> dict[str, str]:
        region_url = self.region_url
        if region_url is None:
            raise RuntimeError("NetSchool client is not initialized")
        with self._lock:
            self.auth_status = "processing"
            self.auth_error = None
        try:
            self._run_async(self._initialize(region_url))
            client = self.client
            if client is None:
                raise RuntimeError("NetSchool client initialization failed")
            self._run_async(client.login_with_cookies(cookies))
        except Exception as exc:
            message = self._authentication_error(exc)
            with self._lock:
                self.auth_status = "failed"
                self.auth_error = message
            raise RuntimeError(message) from exc
        with self._lock:
            self.auth_status = "completed"
            self.auth_error = None
            self.account_id = "local"
        return {"status": "completed"}

    def login_with_session_stores(
        self,
        session_stores_json: str,
        cookies: str,
    ) -> dict[str, str]:
        region_url = self.region_url
        if region_url is None:
            raise RuntimeError("NetSchool client is not initialized")
        session_stores = json.loads(session_stores_json)
        if not isinstance(session_stores, list) or not all(
            isinstance(value, str) for value in session_stores
        ):
            raise RuntimeError("Invalid NetSchool session-store data")
        with self._lock:
            self.auth_status = "processing"
            self.auth_error = None
        try:
            self._run_async(self._initialize(region_url))
            client = self.client
            if client is None:
                raise RuntimeError("NetSchool client initialization failed")
            received_at = time.time()
            received_cookie_names = _cookie_names(cookies)
            for part in cookies.split(";"):
                name, separator, value = part.strip().partition("=")
                if separator and name:
                    client._http.set_cookie(name, value)

            _AUTH_LOGGER.warning(
                "WebView auth capture: received_at_epoch_ms=%d session_store_candidates=%d "
                "cookie_names=%s python_cookie_jar=%s browser_cookie_expiry=unavailable",
                int(received_at * 1000),
                len(session_stores),
                received_cookie_names,
                _cookie_jar_metadata(client),
            )
            last_auth_error: Exception | None = None
            isolated_probes_completed = False
            for candidate_index, session_store in enumerate(session_stores, start=1):
                request_started_at = time.time()
                try:
                    self._run_async(client.login_with_session_store(session_store))
                    break
                except LoginError as exc:
                    last_auth_error = exc
                except httpx.HTTPStatusError as exc:
                    if exc.response.status_code not in {401, 403}:
                        raise
                    if (
                        exc.response.status_code == 401
                        and exc.request.url.path.endswith("/student/diary/init")
                    ):
                        failed_at = time.time()
                        response = exc.response
                        request = exc.request
                        safe_response_headers = {
                            name: response.headers[name]
                            for name in _SAFE_401_RESPONSE_HEADERS
                            if name in response.headers
                        }
                        _AUTH_LOGGER.warning(
                            "NetSchool diary/init rejected: status=401 candidate=%d "
                            "failure_at_epoch_ms=%d elapsed_since_capture_ms=%d "
                            "request_duration_ms=%d "
                            "request_cookie_names=%s token=%s "
                            "response_header_names=%s safe_response_headers=%s "
                            "response_set_cookie=%s",
                            candidate_index,
                            int(failed_at * 1000),
                            int((failed_at - received_at) * 1000),
                            int((failed_at - request_started_at) * 1000),
                            _cookie_names(request.headers.get("cookie", "")),
                            _token_metadata(request.headers.get("at")),
                            sorted(response.headers.keys()),
                            safe_response_headers,
                            _set_cookie_metadata(response),
                        )
                        if not isolated_probes_completed:
                            self._run_async(
                                self._probe_session_auth_modes(
                                    client,
                                    request.headers.get("at"),
                                )
                            )
                            isolated_probes_completed = True
                    last_auth_error = exc
            else:
                if last_auth_error is None:
                    raise RuntimeError("No NetSchool access token was found")
                raise last_auth_error
        except Exception as exc:
            message = self._authentication_error(exc)
            with self._lock:
                self.auth_status = "failed"
                self.auth_error = message
            raise RuntimeError(message) from exc
        with self._lock:
            self.auth_status = "completed"
            self.auth_error = None
            self.account_id = "local"
        return {"status": "completed"}

    async def _probe_session_auth_modes(
        self,
        client: NetSchool,
        access_token: str | None,
    ) -> None:
        api_session = client._http
        api_client = api_session._get_active_client()
        original_cookies = api_client.cookies
        original_token = api_client.headers.get("at")
        try:
            for mode in ("cookies_only", "token_only"):
                if mode == "cookies_only":
                    api_client.cookies = _copy_cookies(original_cookies)
                    api_client.headers.pop("at", None)
                else:
                    if not access_token:
                        _AUTH_LOGGER.warning(
                            "NetSchool auth isolation probe skipped: mode=%s reason=no_token",
                            mode,
                        )
                        continue
                    api_client.cookies = httpx.Cookies()
                    api_client.headers["at"] = access_token

                try:
                    response = await api_session.get("student/diary/init")
                except httpx.HTTPStatusError as exc:
                    response = exc.response
                except (httpx.TransportError, ServerUnavailable) as exc:
                    _AUTH_LOGGER.warning(
                        "NetSchool auth isolation probe: mode=%s transport_error=%s",
                        mode,
                        type(exc).__name__,
                    )
                    continue

                request = response.request
                safe_response_headers = {
                    name: response.headers[name]
                    for name in _SAFE_401_RESPONSE_HEADERS
                    if name in response.headers
                }
                _AUTH_LOGGER.warning(
                    "NetSchool auth isolation probe: mode=%s status=%d "
                    "request_cookie_names=%s token=%s response_header_names=%s "
                    "safe_response_headers=%s response_set_cookie=%s",
                    mode,
                    response.status_code,
                    _cookie_names(request.headers.get("cookie", "")),
                    _token_metadata(request.headers.get("at")),
                    sorted(response.headers.keys()),
                    safe_response_headers,
                    _set_cookie_metadata(response),
                )
        finally:
            api_client.cookies = original_cookies
            if original_token is None:
                api_client.headers.pop("at", None)
            else:
                api_client.headers["at"] = original_token

    def start_qr_authentication(self, school: str | None = None, timeout: int = 120) -> dict[str, Any]:
        return self._start_authentication(
            self._run_qr_authentication,
            (school, timeout),
        )

    def start_password_authentication(
        self,
        esia_login: str,
        esia_password: str,
        school: str | None = None,
        timeout: int = 30,
    ) -> dict[str, Any]:
        if self.region_url is None:
            raise RuntimeError("NetSchool client is not initialized")
        if not esia_login.strip() or not esia_password:
            raise RuntimeError("Логин и пароль Госуслуг не могут быть пустыми")
        return self._start_authentication(
            self._run_password_authentication,
            (esia_login, esia_password, school, timeout),
        )

    def _run_password_authentication(
        self,
        esia_login: str,
        esia_password: str,
        school: str | None,
        timeout: int,
    ) -> None:
        region_url = self.region_url
        if region_url is None:
            self.auth_status = "failed"
            self.auth_error = "NetSchool client is not initialized"
            return

        with self._lock:
            self.auth_status = "processing"
        previous_client = self.client
        verified_client = _VerifiedESIANetSchool(region_url)

        async def otp_callback(mfa_type: str, mfa_info: dict[str, Any]) -> str:
            future = asyncio.get_running_loop().create_future()
            prompt = {
                "type": mfa_type,
                "phone": mfa_info.get("phone"),
                "code_length": mfa_info.get("code_length"),
                "timeout_seconds": mfa_info.get("verify_timeout_secs"),
            }
            with self._lock:
                self.mfa_prompt = prompt
                self._mfa_future = future
                self.auth_status = "waiting_for_mfa"
            try:
                return await future
            finally:
                with self._lock:
                    if self._mfa_future is future:
                        self._mfa_future = None
                        self.mfa_prompt = None
                        if self.auth_status == "waiting_for_mfa":
                            self.auth_status = "processing"

        async def user_callback(users: list[dict[str, Any]]) -> int:
            del users
            return 0

        async def login() -> None:
            authenticated = False
            try:
                await verified_client.login_via_gosuslugi(
                    esia_login,
                    esia_password,
                    school=school,
                    timeout=timeout,
                    otp_callback=otp_callback,
                    user_callback=user_callback,
                )
                if previous_client is not None:
                    await previous_client._http.close()
                self.client = verified_client
                authenticated = True
            finally:
                if not authenticated:
                    await verified_client._http.close()

        self._run_authentication(login())

    def submit_mfa_code(self, code: str) -> dict[str, str]:
        normalized_code = code.strip()
        if not normalized_code:
            raise RuntimeError("Код подтверждения не может быть пустым")
        with self._lock:
            future = self._mfa_future
            loop = self._loop
            if future is None or loop is None:
                raise RuntimeError("Ожидание кода подтверждения не активно")
            self._mfa_future = None
            self.mfa_prompt = None
            self.auth_status = "processing"

        def submit_code() -> None:
            if not future.done():
                future.set_result(normalized_code)

        loop.call_soon_threadsafe(submit_code)
        return {"status": "submitted"}

    def _start_authentication(
        self,
        target: Any,
        args: tuple[Any, ...],
    ) -> dict[str, Any]:
        if self._auth_thread and self._auth_thread.is_alive():
            return self.get_authentication_status()
        self.auth_status = "pending"
        self.qr_payload = None
        self.auth_error = None
        self.mfa_prompt = None
        self._mfa_future = None
        self._cancel_auth_requested = False
        self._auth_thread = threading.Thread(
            target=target,
            args=args,
            daemon=True,
        )
        self._auth_thread.start()
        return self.get_authentication_status()

    def _run_qr_authentication(self, school: str | None, timeout: int) -> None:
        client = self.client
        if client is None:
            self.auth_status = "failed"
            self.auth_error = "Connector is not initialized"
            return

        async def qr_callback(payload: str) -> None:
            with self._lock:
                self.qr_payload = payload
                self.auth_status = "waiting_for_confirmation"

        async def scan_callback(event: dict[str, Any]) -> None:
            del event
            with self._lock:
                self.auth_status = "processing"

        async def user_callback(users: list[dict[str, Any]]) -> int:
            del users
            return 0

        async def login() -> None:
            for attempt in range(3):
                try:
                    await client.login_via_gosuslugi_qr(
                        qr_callback=qr_callback,
                        qr_timeout=timeout,
                        school=school,
                        scan_callback=scan_callback,
                        user_callback=user_callback,
                    )
                    return
                except ConnectionError:
                    if attempt == 2:
                        raise
                    with self._lock:
                        self.qr_payload = None
                        self.auth_status = "retrying"
                    await asyncio.sleep(attempt + 1)

        self._run_authentication(login())

    def _run_authentication(self, coroutine: Any) -> None:
        try:
            auth_future = self._submit_async(coroutine)
            with self._lock:
                self._auth_future = auth_future
                cancel_requested = self._cancel_auth_requested
            if cancel_requested:
                auth_future.cancel()
            auth_future.result()
            with self._lock:
                if self.auth_status != "cancelled":
                    self.auth_status = "completed"
                    self.account_id = "local"
        except concurrent.futures.CancelledError:
            with self._lock:
                self.auth_status = "cancelled"
                self.mfa_prompt = None
                self._mfa_future = None
        except TimeoutError:
            with self._lock:
                self.auth_status = "expired"
                self.mfa_prompt = None
                self._mfa_future = None
        except Exception as exc:
            with self._lock:
                self.auth_status = "failed"
                self.auth_error = self._authentication_error(exc)
                self.mfa_prompt = None
                self._mfa_future = None
        finally:
            with self._lock:
                self._auth_future = None

    @staticmethod
    def _authentication_error(error: Exception) -> str:
        detail = str(error).casefold()
        if "certificate_verify_failed" in detail or "certificate verify failed" in detail:
            return (
                "Не удалось проверить сертификат Госуслуг. "
                "Парольный вход остановлен для защиты данных."
            )
        if "max_quiz" in detail or "quiz-max" in detail:
            if "пропуск недоступен" in detail or "skippable" in detail:
                return (
                    "Госуслуги требуют обязательную настройку MAX, пропустить её нельзя. "
                    "Завершите настройку в официальном приложении и начните вход заново."
                )
            return (
                "Госуслуги запросили настройку MAX. Если в их окне доступно "
                "«Пропустить» или крестик, выберите этот официальный вариант "
                "и повторите вход."
            )
        if "неверный код подтверждения" in detail or "invalid code" in detail:
            return "Код подтверждения не принят. Проверьте код выбранного способа и повторите вход."
        if type(error).__name__ == "MFAError":
            return (
                "Госуслуги отклонили дополнительную проверку. Проверьте код и "
                "завершите или пропустите настройку MAX, если Госуслуги предлагают такой вариант."
            )
        if type(error).__name__ == "SessionExpired":
            detail = str(error).strip()
            return (
                f"NetSchool не принял сессию: {detail}"
                if detail
                else "NetSchool не принял сессию."
            )
        if isinstance(error, ConnectionError):
            return (
                "Связь с серверами авторизации прервалась. "
                "Проверьте интернет и попробуйте войти ещё раз."
            )
        if type(error).__name__ == "HTTPStatusError":
            return f"NetSchool API вернул ошибку: {error}"
        messages = {
            "ESIAInvalidCredentials": "Неверный логин или пароль Госуслуг.",
            "InvalidCredentials": "Неверный логин или пароль Госуслуг.",
            "LoginRejected": "Госуслуги или NetSchool отклонили вход.",
            "AccountLocked": "Вход временно заблокирован после нескольких попыток.",
            "ESIAError": "Госуслуги не подтвердили вход.",
            "ServerUnavailable": "Сервер авторизации временно недоступен.",
        }
        return messages.get(type(error).__name__, type(error).__name__)

    def cancel_authentication(self) -> dict[str, str]:
        with self._lock:
            if self.auth_status in {
                "pending",
                "waiting_for_confirmation",
                "waiting_for_mfa",
                "processing",
                "retrying",
            }:
                self._cancel_auth_requested = True
                self.auth_status = "cancelled"
                auth_future = self._auth_future
                auth_thread = self._auth_thread
            else:
                auth_future = None
                auth_thread = None
        if auth_future is not None:
            auth_future.cancel()
        if auth_thread is not None and auth_thread is not threading.current_thread():
            auth_thread.join(timeout=2)
        return {"status": self.auth_status}

    def get_authentication_status(self) -> dict[str, Any]:
        with self._lock:
            return {
                "status": self.auth_status,
                "qr_payload": self.qr_payload,
                "error": self.auth_error,
                "mfa_prompt": dict(self.mfa_prompt) if self.mfa_prompt else None,
            }

    def logout(self) -> dict[str, str]:
        if self.client is not None:
            self._run_async(self.client._http.close())
        self.client = None
        self.account_id = None
        self.auth_status = "pending"
        self.qr_payload = None
        self.auth_error = None
        self.mfa_prompt = None
        self._mfa_future = None
        return {"status": "logged_out"}

    def get_diary(self, start: str | None = None, end: str | None = None) -> dict[str, Any]:
        start_date = date.fromisoformat(start) if start else None
        end_date = date.fromisoformat(end) if end else None
        diary = self._run_async(self._call_async("diary", start=start_date, end=end_date))
        return self._mapper.diary(diary)

    def get_assigned_marks(self, subject: str | None = None) -> list[dict[str, Any]]:
        marks = self._run_async(self._call_async("assigned_marks", subject=subject))
        return [self._mapper.assigned_mark(mark) for mark in marks]

    def get_total_marks(self, subject: str | None = None) -> list[dict[str, Any]]:
        marks = self._run_async(self._call_async("total_marks", subject=subject))
        return [self._mapper.total_mark(mark) for mark in marks]

    def get_calculated_grades(
        self,
        start: str,
        end: str,
        subject: str | None = None,
    ) -> list[dict[str, Any]]:
        grades = self._run_async(
            self._call_async(
                "term_grades",
                start=date.fromisoformat(start),
                end=date.fromisoformat(end),
                subject=subject,
            )
        )
        return [self._mapper.subject_grades(grade) for grade in grades]

    def get_homework(
        self,
        start: str | None = None,
        end: str | None = None,
        subject: str | None = None,
    ) -> list[dict[str, Any]]:
        diary = self._run_async(
            self._call_async(
                "diary",
                start=date.fromisoformat(start) if start else None,
                end=date.fromisoformat(end) if end else None,
            )
        )
        result: list[dict[str, Any]] = []
        for day in diary.schedule:
            for lesson in day.lessons:
                if subject is not None and lesson.subject != subject:
                    continue
                for assignment in lesson.assignments:
                    result.append(self._mapper.assignment(assignment, day.day))
        return result

    def get_homework_details(self, assignment_id: int) -> dict[str, Any]:
        details = self._run_async(self._call_async("assignment_details", assignment_id))
        return self._mapper.assignment_details(details)

    def get_subjects(self) -> list[dict[str, Any]]:
        subjects = self._run_async(self._call_async("subjects"))
        return [{"id": item.id, "name": item.name} for item in subjects]

    def get_reporting_periods(self) -> list[dict[str, Any]]:
        periods = self._run_async(self._call_async("reporting_periods"))
        return [
            {"id": item.id, "name": item.name, "start": str(item.start) if item.start else None,
             "end": str(item.end) if item.end else None}
            for item in periods
        ]

    def get_bell_schedule(self) -> list[dict[str, Any]]:
        bells = self._run_async(self._call_async("bell_schedule"))
        return [self._mapper.bell_time(item) for item in bells]

    async def _call_async(self, method_name: str, *args: Any, **kwargs: Any) -> Any:
        if self.client is None:
            raise RuntimeError("NetSchool session is unavailable")
        method = getattr(self.client, method_name)
        return await method(*args, **kwargs)

    def _run_async(self, coroutine: Any) -> Any:
        return self._submit_async(coroutine).result()

    def _submit_async(self, coroutine: Any) -> concurrent.futures.Future[Any]:
        with self._loop_lock:
            if self._loop is None:
                self._loop = asyncio.new_event_loop()
                self._loop_thread = threading.Thread(
                    target=self._loop.run_forever,
                    name="netschool-asyncio",
                    daemon=True,
                )
                self._loop_thread.start()
            loop = self._loop
        return asyncio.run_coroutine_threadsafe(coroutine, loop)

    @property
    def _mapper(self) -> "Mapper":
        return Mapper()


class Mapper:
    @staticmethod
    def _date(value: Any) -> str | None:
        return value.isoformat() if value is not None else None

    @staticmethod
    def _time(value: Any) -> str | None:
        if value is None:
            return None
        if hasattr(value, "isoformat"):
            return value.isoformat()
        return str(value)

    def attachment(self, item: Any) -> dict[str, Any]:
        return {"id": item.id, "name": item.name, "description": item.description}

    def assignment(self, item: Any, lesson_date: date | None) -> dict[str, Any]:
        return {
            "id": item.id,
            "comment": item.comment,
            "kind": item.kind,
            "kind_abbr": item.kind_abbr,
            "content": item.content,
            "mark": item.mark,
            "weight": item.weight,
            "is_duty": item.is_duty,
            "lesson_date": self._date(lesson_date),
            "deadline": self._date(item.deadline),
            "mark_text": item.mark_text,
            "special_mark_code": item.special_mark_code,
            "special_mark_description": item.special_mark_description,
            "mark_set_date": self._date(item.mark_set_date),
            "mark_set_at": item.mark_set_at.isoformat() if item.mark_set_at else None,
            "attachments": [self.attachment(value) for value in item.attachments],
            "published_at": item.published_at.isoformat() if item.published_at else None,
        }

    def lesson(self, item: Any) -> dict[str, Any]:
        return {
            "id": f"{item.day.isoformat()}-{item.number}" if item.day else f"{item.number}-{item.subject}",
            "day": self._date(item.day),
            "start": self._time(item.start),
            "end": self._time(item.end),
            "room": item.room,
            "number": item.number,
            "subject": item.subject,
            "assignments": [self.assignment(value, item.day) for value in item.assignments],
            "classmeeting_id": item.classmeeting_id,
            "is_distance": item.is_distance,
            "distance_meeting_id": item.distance_meeting_id,
            "relay": item.relay,
            "teacher": item.teacher or None,
            "topic": item.topic or None,
            "absence": item.absence or None,
            "extra_activity": item.extra_activity,
            "add_education": item.add_education,
        }

    def diary(self, item: Any) -> dict[str, Any]:
        return {
            "start": self._date(item.start),
            "end": self._date(item.end),
            "class_name": item.class_name,
            "term_name": item.term_name,
            "schedule": [
                {"day": self._date(day.day),
                 "lessons": [self.lesson(lesson) for lesson in day.lessons]}
                for day in item.schedule
            ],
        }

    def assigned_mark(self, item: Any) -> dict[str, Any]:
        return {
            "subject": item.subject,
            "assignment_type": item.assignment_type,
            "topic": item.topic,
            "lesson_date": self._date(item.lesson_date),
            "mark_set_date": self._date(item.mark_set_date),
            "mark_text": item.mark_text,
            "numeric_mark": item.numeric_mark,
            "special_mark_code": item.special_mark_code,
            "special_mark_description": item.special_mark_description,
        }

    def total_mark(self, item: Any) -> dict[str, Any]:
        return {
            "order": item.order,
            "subject": item.subject,
            "period_marks": item.period_marks,
            "year_mark": item.year_mark,
            "exam_mark": item.exam_mark,
            "final_mark": item.final_mark,
        }

    def subject_grades(self, item: Any) -> dict[str, Any]:
        return {
            "subject": item.subject,
            "marks": [[mark, weight] for mark, weight in item.marks],
            "average_calculated": item.average,
            "weighted_average_calculated": item.weighted_average,
        }

    def assignment_details(self, item: Any) -> dict[str, Any]:
        return {
            "id": item.id,
            "name": item.name,
            "subject_group": item.subject_group,
            "teachers": [{"id": teacher.id, "name": teacher.name} for teacher in item.teachers],
            "weight": item.weight,
            "date": self._date(item.date),
            "description": item.description,
            "attachments": [self.attachment(value) for value in item.attachments],
        }

    def bell_time(self, item: Any) -> dict[str, Any]:
        return {
            "weekday": item.weekday,
            "shift": item.shift,
            "number": item.number,
            "start": self._time(item.start),
            "end": self._time(item.end),
            "id": item.id,
            "variant_id": item.variant_id,
            "used": item.used,
        }
