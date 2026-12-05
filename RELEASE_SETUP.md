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

Не меняй Keystore и alias после первого опубликованного релиза.

## Отправка изменений и опциональный релиз

Запусти скрипт из корня репозитория на актуальной ветке `main`:

```bash
./scripts/release.sh
```

Сначала скрипт спросит, выпускать ли новую версию. Если ответить `n` или просто
нажать Enter, он отправит изменения без изменения версии и тега. Если ответить
`y`, скрипт дополнительно спросит версию (`0.1.2` или `v0.1.2`) и увеличит
`versionCode`.

В обоих режимах скрипт попросит понятное сообщение коммита, покажет список
изменений и запросит подтверждение. Затем он создаст ветку, отправит её по SSH
и откроет Pull Request через GitHub CLI. После успешных проверок слей PR;
скрипт дождётся слияния и вернётся на `main`. В режиме релиза он также отправит
тег, запускающий сборку APK и публикацию GitHub Release.

Автоматические заметки GitHub по PR попадают в `latest.json` и показываются
пользователю в приложении.

Проверь, что:

- `origin` настроен на SSH URL;
- GitHub CLI установлен и авторизован (`gh auth login --hostname github.com --git-protocol ssh`);
- PR нужно слить вручную после успешного CI, пока запущен скрипт;
- все нужные для релиза файлы находятся в поддерживаемых папках проекта;
- GitHub Actions secrets настроены.

Файлы сборки в `.gradle`, `.kotlin`, `build`, `app/build` и `app/release`, а также
локальные конфигурации и секреты в коммит не добавляются.

## Защита ветки `main`

Для импорта подготовлен файл [protect-main.json](./protect-main.json). Перед
импортом отправь workflows в `main` и проверь на PR, что успешные проверки называются
`CI / verify (pull_request)`, `CodeQL / analyze (pull_request)` и
`Dependency Review / review (pull_request)`. Затем в репозитории открой
**Settings → Rules → Rulesets → Import a ruleset** и выбери JSON.

Ruleset применяется к `main`: требует PR и успешные три проверки, запрещает
удалять ветку и force-push. Одобрения ревью не требуются; обход правила не разрешён.
Если ruleset уже импортирован, обнови в нём required status checks на точные имена
из успешных проверок выше, а не создавай второй.

CI запускает unit-тесты, Android Lint и debug-сборку. В Actions сохраняются APK
и отчёты на 14 дней. CodeQL анализирует Kotlin/Java при push, PR и еженедельно;
Dependency Review проверяет новые уязвимые зависимости в PR и блокирует уровень
High и выше.

Workflow меток создаёт нужные labels и автоматически ставит их по заголовку PR.
Используй префиксы `[bug]`, `[enhancement]`, `[dependencies]`, `[maintenance]`
или `[breaking-change]`; также работают Conventional Commit префиксы из
[шаблона PR](./.github/pull_request_template.md). Это позволит release notes
раскладывать изменения по категориям.

Dependency Review использует граф зависимостей репозитория; если он выключен,
включи его в **Settings → Code security and analysis → Dependency graph**.

## Ручной релиз

Создай тег или запусти workflow вручную:

```bash
git tag v0.0.2
git push origin v0.0.2
```

Workflow публикует `lessonly-release.apk` и asset `latest.json`. Постоянная ссылка на манифест:
`https://github.com/Vlaaaaclav/Lessononly/releases/latest/download/latest.json`
