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

## Релиз

Создай тег или запусти workflow вручную:

```bash
git tag v0.0.2
git push origin v0.0.2
```

Workflow публикует `lessonly-release.apk` и asset `latest.json`. Постоянная ссылка на манифест:
`https://github.com/Vlaaaaclav/Lessononly/releases/latest/download/latest.json`
