# Сборка и запуск

Открывайте корневой `pom.xml` в IntelliJ IDEA. Используйте JDK 17 и Maven 3.9.x. Модуль расчёта реки использует Java 17. Исходники игры совместимы с Java 8 для GWT и мобильных платформ. Для первой сборки Maven загружает зависимости из Maven Central, для Android также из Google Maven. Во время игры микрофон работает локально.

| Платформа | Команда в корне | Результат |
| --- | --- | --- |
| Тесты | `mvn -pl core test` | Отчёты в `core/target/surefire-reports` |
| Windows, Linux, macOS | `mvn clean verify` | `desktop/target/ushutrace.jar` с нативными библиотеками |
| Веб | `mvn -Pweb -pl web -am clean package` | `web/target/site/` |
| Android | `mvn -Pandroid -pl android -am clean package` | `android/target/ushutrace-debug.apk` |
| iOS, проверка Java | `mvn -Pios -pl ios -am clean package` | JAR с классами запуска RoboVM |
| Все эти цели вместе | `mvn clean verify -Pweb,android,ios` | Сборка из GitHub Actions |

Все команды запускайте из корня репозитория. Для Windows PowerShell список профилей берите в кавычки, например `mvn clean verify "-Pweb,android,ios"`. Для изменения кода достаточно перезапустить нужный профиль. После изменения зависимостей Android очищайте сборку командой `clean`.

## Компьютер

В Windows и Linux выполните `java -jar desktop/target/ushutrace.jar`. В macOS для LWJGL нужен первый поток, запускайте `java -XstartOnFirstThread -jar desktop/target/ushutrace.jar`. Для микрофона разрешите доступ приложению Java в настройках ОС.

## Браузер

Готовые [игра](https://eljah.github.io/ushutrace/) и [атлас](https://eljah.github.io/ushutrace/atlas/) размещены в ветке `gh-pages`. Содержимое `web/target/site/` можно разместить целиком в подпапке статического хостинга. Для локального запуска подходит любой HTTP-сервер с корнем в этой папке. Например, при установленном JDK 18 или новее можно вызвать `jwebserver -d "$PWD/web/target/site" -p 8080` в Bash. Откройте [localhost](http://localhost:8080/). При сборке для отладки добавляйте `-Dgwt.optimize=0`.

Браузеру нужны WebGL и JavaScript. Для голосовых команд необходимы HTTPS или localhost, разрешение микрофона, AudioWorklet и Web Worker. При первом включении браузер загружает с того же сайта [модели голоса](voice.md), распознавание работает на устройстве. Веб-сборка не регистрирует сервис-воркер и не гарантирует повторное открытие страницы без сервера. Образцы команд и состав сохраняются в хранилище текущего сайта.

## Android

Укажите каталог Android SDK в `ANDROID_HOME` и установите нужные компоненты через Android Studio или `sdkmanager "platforms;android-35" "build-tools;35.0.1"`. Минимальная версия Android 7.0, API 24. Варианты ABI в одном APK — arm64-v8a, armeabi-v7a, x86_64 и x86.

Maven копирует зависимости сборки. Программа `android/BuildApk.java` извлекает ресурсы и classes.jar из AAR, вызывает AAPT2, javac, D8, добавляет нативные библиотеки, выполняет zipalign и проверяет подпись через apksigner. Этот сценарий учитывает только используемые в игре библиотеки. При добавлении нового AAR проверьте его манифест и транзитивные зависимости вручную. Автоматического слияния манифестов здесь нет.

Для установки по USB выполните `adb install -r android/target/ushutrace-debug.apk`. Это тестовая сборка. Ключ для неё создаётся в `~/.android/ushutrace-debug.keystore`. При сборке на другой машине или при новом запуске GitHub Actions ключ будет отличаться. Android не разрешит обновление поверх версии с другим ключом. При удалении приложения удаляются и обученные команды. Для постоянного распространения понадобится собственный закрытый ключ релиза.

## iPhone и iPad

Для нативной сборки нужны macOS, Xcode с установленным SDK iOS и RoboVM. Установите общее ядро в локальный репозиторий командой `mvn -Pios -pl ios -am clean install`. Затем выполните `mvn -f ios/pom.xml robovm:iphone-sim` для симулятора или `mvn -f ios/pom.xml robovm:archive` для архива. Для устройства настройте подпись и профиль подготовки, совпадающий с идентификатором `ru.eljah.ushu` в `ios/Info.plist`. Поддерживаются свойства Maven `robovm.iosSignIdentity` и `robovm.iosProvisioningProfile`. CI на Linux проверяет только компиляцию Java-кода iOS.
