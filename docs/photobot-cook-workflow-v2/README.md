# Фотобот V2: вход для Android-разработки

## Android 3.3.32 (20261217), 30.12.2026

Обновление `com.example.photovchistotu` собрано из полной локальной базы
3.3.31 (Kit 4.1), изменений защиты от дублей из `163753e` и нового номера
версии. Ветка PR #9 сама по себе не является полной релизной базой.
Для следующего обновления используйте проверенный архив `source-3.3.32-local.zip`
с `manifest332.json` (250 файлов в app), а не старую сборку из Git.

При создании сотрудника в смене введите фамилию и имя существующего сотрудника
филиала. При одном совпадении ожидается «Сотрудник уже есть в базе»,
при нескольких нужно уточнить отчество. Автоматического объединения нет.

Проверено: 71 модульный тест, обновление поверх подписанной 3.3.31 на
эмуляторе в main и pizza с сохранением смены и истории, доставка трёх
отложенных фото по одному разу в каждом изолированном сценарии. Ответы
capabilities совпали в 38 из 38 сравнений. Проверка на телефоне отдельно.

SHA-256 скачанного APK: `d845443285627f3feafec344cee54b12c2e3cdc7ec52a2f56f9d26b277cecd11`.
Для возврата на уже обновлённых телефонах нужна сборка из предыдущих
исходников с тем же сертификатом и большим versionCode. Не удаляйте
приложение и не очищайте данные: в очереди могут оставаться фотографии.

## Историческая справка

**Версия:** PHOTOBOT_COOK_WORKFLOW_V2_20261105. Кандидат Android 3.3.3 в `1abf02f` поддерживает пофилиальную проверку возможностей; CI на эмуляторах выполняется, полная проверка в рабочем филиале ещё впереди.

Задача общая для двух репозиториев. Канонический пакет находится в frontpad-parsers; его ветка до слияния — codex/photobot-cook-workflow-v2-spec. Не ограничивать работу только экраном выбора повара.

## После пилота 3.3.9

- [ ] На экране «Смена» дать возможность убрать сотрудника из текущего состава, не скрывая его из справочника филиала. Для новых фото он больше не предлагается; у уже снятых фото, включая очередь без сети, сохраняется прежний автор.

## Что прочитать

- [Полная задача TASK.md](https://github.com/fan19zenit-sketch/frontpad-parsers/blob/codex/photobot-cook-workflow-v2-spec/operations/photo_platform/docs/cook_workflow_v2/TASK.md).
- [Этапы S0–S8](https://github.com/fan19zenit-sketch/frontpad-parsers/blob/codex/photobot-cook-workflow-v2-spec/operations/photo_platform/docs/cook_workflow_v2/IMPLEMENTATION_PLAN.md).
- [Общий контракт данных](https://github.com/fan19zenit-sketch/frontpad-parsers/blob/codex/photobot-cook-workflow-v2-spec/operations/photo_platform/docs/cook_workflow_v2/DATA_CONTRACT.md).
- [Android, локальная копия](ANDROID.md).
- [Проверки](https://github.com/fan19zenit-sketch/frontpad-parsers/blob/codex/photobot-cook-workflow-v2-spec/operations/photo_platform/docs/cook_workflow_v2/TEST_MATRIX.md).
- [Runtime и выпуск](https://github.com/fan19zenit-sketch/frontpad-parsers/blob/codex/photobot-cook-workflow-v2-spec/operations/photo_platform/docs/cook_workflow_v2/RUNTIME_AND_RELEASE.md).
- [Прогресс всей задачи](https://github.com/fan19zenit-sketch/frontpad-parsers/blob/codex/photobot-cook-workflow-v2-spec/operations/photo_platform/docs/cook_workflow_v2/PROGRESS.md).
- [Один текст для запуска Codex](https://github.com/fan19zenit-sketch/frontpad-parsers/blob/codex/photobot-cook-workflow-v2-spec/operations/photo_platform/docs/cook_workflow_v2/START_CODEX.md).

ANDROID.md здесь — точная копия канонического технического раздела той же версии. Если меняется контракт/поведение, обновить оба документа и общий DATA_CONTRACT, не создавать расходящиеся требования. Ссылка DATA_CONTRACT.md внутри технического текста означает документ backend-пакета.

## Ключевые решения

После 11:00 один раз подтвердить поваров, операторов и основного повара. Дополнительный выбран на один успешно сохранённый снимок; основной возвращается после локальной записи. Сведения о сотруднике фиксируются у фото до отправки, переживают retry и читаются обоими отправителями. Приложение не вводит номера заказов и не выбирает уроки: категория/продукт/причина относятся к QC в MAX.

Целевой flavor — clean, package com.example.photovchistotu. Обычная Bluetooth-съёмка остаётся одним действием. Очередь, история, worker/service и legacy flavor сохраняются. Нужны сохраняющая Room 1→2 и совместимый API с подтверждением метаданных.

Активный backend расположен в **frontpad-parsers/operations/photo_platform/apps/photo_backend**. Копия android/backend не является местом новой серверной реализации. Старое ограничение «APK не менять, остановиться на M0–M3» отменено; весь объём — S0–S8.

## Сборка и результат

Штатная проверочная команда после проверки SDK/JDK и доступных Gradle tasks: ./gradlew :app:assembleCleanDebug. Windows: .\gradlew.bat :app:assembleCleanDebug. Ожидаемый стандартный путь: app/build/outputs/apk/clean/debug/app-clean-debug.apk; фактический путь проверить по результату сборки.

Подписанный кандидат 3.3.3/20261110 использует сертификат, совпадающий с проверенной 3.2.0, но обновление с очередью именно на 3.3.3 и работа на физическом телефоне ещё не проверены. Кандидат 3.3.2 исторический: пофилиальный запуск требует 3.3.3. Устанавливать только поверх приложения, не удаляя его и не очищая данные. Актуальная сборка, хеш и адрес готового APK — в PROGRESS.md backend-репозитория.
