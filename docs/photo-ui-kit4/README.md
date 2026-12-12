# Фото в чистоту: Sushi Go UI Kit 4.0

Оформление включено в [рабочий APK 3.3.23 на Диске](../releases/PHOTOBOT_MAP.md#apk-3323). Демонстрационная сборка ниже остаётся отдельной.

Ветка оформления поверх `de34d3e`. Ориентир: [Sushi Go UI Kit 4.0](https://github.com/fan19zenit-sketch/sushigo-ui-kit/tree/v4.0.0/v4.0), приложение «Финансы». Для Android цвета и состояния перенесены в ресурсы и нативные контролы. Без WebView и удалённой загрузки шрифтов.

- Тёмная тема по умолчанию. «История» > меню > «Оформление»: тёмная, светлая, как на телефоне. Выбор доступен и на экране подключения.
- Камера и просмотр фото всегда тёмные. Режимы в рабочей версии определяются возможностями сервера и типом телефона, не темой.
- Заголовки: Unbounded 620, локальный статический экземпляр [Google Fonts](https://github.com/google/fonts/tree/main/ofl/unbounded) с лицензией в `app/src/clean/assets/fonts`. Числа: Manrope. Текст и кнопки: Golos. Знак взят из `v4.0/assets/brand-icon.png`.
- Код демонстрационного запуска находится только в `src/cleanPreview`. Демо использует отдельный пакет `com.example.photovchistotu.preview`, фиктивный состав и не имеет разрешения INTERNET. Не использовать для рабочих снимков: фото не попадут в MAX.

## Сравнение на эмуляторе

Тестовые имена, данные и статусы. Для камеры использовано изображение виртуальной камеры, не реальная кухня.

| Было | Стало | Светлая тема |
| --- | --- | --- |
| ![Подключение](before-setup.png) | ![Подключение](dark-setup.png) | ![Подключение](light-setup.png) |
| ![Смена](before-shift.png) | ![Смена](dark-shift.png) | ![Смена](light-shift.png) |
| ![История](before-history.png) | ![История](dark-history.png) | ![История](light-history.png) |

| Камера | Заготовки | Списание | Закупки | Чистота |
| --- | --- | --- | --- | --- |
| ![Камера](camera.png) | ![Заготовки](preparation.png) | ![Списание](waste.png) | ![Закупки](purchase.png) | ![Чистота](cleaning.png) |

## Воспроизведение

```powershell
.\gradlew.bat -PofflineInstrumentation=true :app:testCleanDebugUnitTest :app:assembleCleanPreview :app:assembleCleanPreviewAndroidTest :app:compileLegacyDebugKotlin
```

На отдельном эмуляторе установить оба preview APK и запустить:

```powershell
adb shell am instrument -w -e class com.example.simplephotouploader.CookShiftScreenshotTest com.example.photovchistotu.preview.test/androidx.test.runner.AndroidJUnitRunner
```

Тесты подставляют данные локально, в том числе настройки телефона. Не запускать на телефонах филиалов. Скриншоты: `/sdcard/Android/data/com.example.photovchistotu.preview/files/shift-screens/`. Для сравнения тем выгружать снимки отдельно после captureProductWorkflow и captureKitLight: имена файлов повторяются.

Перед массовой установкой нужна проверка рабочей сборки на физическом телефоне в тестовом филиале: установка поверх старой версии, разрешения, сохранение смены и очереди, съёмка, отправка и сверка доставки в MAX. Тестовый APK этого не подтверждает.
