# Сохранения ÜšütRace

## Проверка проекта

Откройте [Cloud Shell](https://shell.cloud.google.com/?project=ushutrace) под администратором проекта `ushutrace` с номером `349405259296`. Скрипт проверит номер и наличие активного платёжного аккаунта. При первом подключении Firebase может потребоваться принять условия в [консоли](https://console.firebase.google.com/).

Для нового Firestore будет выбран регион `europe-west1`. Сервис Cloud Run работает в том же регионе, от 0 до 2 экземпляров. Возможны расходы на облачные ресурсы. Перед запуском ознакомьтесь с описанием разрешений и проверок в `server/README.md`.

## Первый запуск

В терминале Cloud Shell скачайте сервер и запустите развёртывание одной командой.

```bash
git clone --branch main --depth 1 --filter=blob:none --sparse https://github.com/Eljah/ushutrace.git ushutrace-cloud &&
  cd ushutrace-cloud &&
  git sparse-checkout set server &&
  bash server/deploy.sh
```

Если вы уже в корне актуальной копии репозитория, достаточно команды

```bash
bash server/deploy.sh
```

Разрешите Cloud Shell обращаться к проекту через gcloud. Скачивать ключи сервисных аккаунтов не требуется. Дождитесь сообщения `Ready`. Скрипт проверит конфигурацию и отказ в доступе к сохранениям без входа.

## Вход в игру

На [сайте игры](https://eljah.github.io/ushutrace/?lang=ru) откройте «Дневник сплава», затем «Войти для синхронизации» и «Новый аккаунт». Для дополнительного входа через Google включите [провайдера Google](https://console.firebase.google.com/project/ushutrace/authentication/providers) и выберите адрес поддержки. Обновлять GitHub Pages после этого не требуется.
