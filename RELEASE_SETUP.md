# Запуск первого релиза Lessonly

## Однократная подготовка Keystore

Создай постоянный ключ вне репозитория:

```bash
keytool -genkeypair -v \
  -keystore lessonly-release.jks \
  -alias lessonly \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -storepass "STORE_PASSWORD" \
  -keypass "KEY_PASSWORD"
```

Сохрани резервную копию `lessonly-release.jks` в надёжном закрытом хранилище. Не добавляй Keystore в Git.

## Локальная конфигурация

Скопируй `release.local.properties.example` в `release.local.properties` и укажи абсолютный путь, пароли, alias и SHA-256 сертификата.

Отпечаток можно получить так:

```bash
keytool -list -v -keystore lessonly-release.jks -alias lessonly
```

## GitHub Secrets

Добавь в GitHub Actions Repository secrets:

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`
- `ANDROID_RELEASE_CERT_SHA256`
- `NETSCHOOL_CLIENT_SECRET`

Не меняй Keystore и alias после первого опубликованного релиза.
`NETSCHOOL_CLIENT_SECRET` должен содержать OAuth client secret NetSchool.
Локально Gradle продолжает читать его из `netschool.local.properties`.

## Автоматический релиз

Запусти скрипт из корня репозитория на актуальной ветке `main`:

```bash
./scripts/release.sh
```

Скрипт спросит версию (`0.1.2` или `v0.1.2`) и понятное сообщение коммита,
покажет список изменений и попросит подтверждение (`Enter` — продолжить,
`n` — отменить). Он увеличит `versionCode`, создаст ветку `release/<версия>`,
отправит её по SSH и откроет Pull Request через GitHub CLI. После успешного CI
слей PR на GitHub; скрипт дождётся слияния, вернётся на `main` и отправит тег.
Тег запускает GitHub Actions, который собирает APK и публикует GitHub Release.

Проверь, что:

- `origin` настроен на SSH URL;
- GitHub CLI установлен и авторизован (`gh auth login --hostname github.com --git-protocol ssh`);
- PR нужно слить вручную после успешного CI, пока запущен скрипт;
- все нужные для релиза файлы находятся в поддерживаемых папках проекта;
- GitHub Actions secrets настроены.

Файлы сборки в `.gradle`, `.kotlin`, `build`, `app/build` и `app/release`, а также
локальные конфигурации и секреты в коммит не добавляются.

## Защита ветки `main`

Файл workflow запускает CI, но сам не включает правила защиты — их нужно задать
в настройках GitHub. Сначала отправь `.github/workflows/ci.yml` в `main` и дождись
успешного запуска, чтобы проверка появилась в списке. Затем в репозитории открой
**Settings → Branches → Add branch protection rule** и укажи:

- Branch name pattern: `main`;
- включи **Require a pull request before merging**; обязательные approvals не нужны;
- включи **Require status checks to pass before merging** и выбери `CI / verify`;
- рекомендуется включить **Block force pushes**.

Теперь изменения в `main` попадут через PR после успешного CI. Скрипт релиза
создаёт такой PR и ждёт, пока ты сольёшь его после проверки.

Проверь, что в **Issues → Labels** существуют метки `bug`, `enhancement`,
`breaking-change`, `dependencies`, `maintenance` и `skip-changelog`. Первые две
используются формами Issues, остальные — для группировки release notes.

## Ручной релиз

Создай тег или запусти workflow вручную:

```bash
git tag v0.0.2
git push origin v0.0.2
```

Workflow публикует `lessonly-release.apk` и asset `latest.json`. Постоянная ссылка на манифест:
`https://github.com/Vlaaaaclav/Lessononly/releases/latest/download/latest.json`
