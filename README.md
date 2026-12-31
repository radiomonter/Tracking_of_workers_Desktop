# DreamHaus Worker Tracking Desktop

Десктопное приложение для Windows для учёта рабочих часов, сотрудников, авансов, истории ставок, расчёта зарплат, Excel-отчётов и двусторонней синхронизации с Google Диском (совместимо с Android-приложением DreamHaus).

![DreamHaus Logo](src/main/resources/dreamhaus_logo.png)

---

## Стек технологий

| Слой | Технология |
|---|---|
| Язык и сборка | Kotlin `2.0.21` (JVM 17/21) + Gradle KTS |
| Интерфейс | Compose for Desktop `1.7.1` (Material 3) |
| Локальная БД | SQLite + SQLDelight `2.0.2` (`%LOCALAPPDATA%\DreamHausWorkerTracking\dreamhaus.db`) |
| Сериализация | `kotlinx.serialization-json` `1.7.3` (формат JSON `v2`) |
| Excel (`.xlsx`) | Apache POI (`poi-ooxml` `5.3.0`) |
| Облако | Google Drive API v3 + OAuth 2.0 Desktop Loopback (`drive.file`) |
| Установщик | `jpackage` / WiX (`packageExe`, `packageMsi`) |

---

## Реализованные разделы и функции

### 1. Табель и расчёт зарплаты (`TimesheetScreen`)
- Сетка **«сотрудники × дни месяца»** с переключением месяцев (`◄` / `►`).
- **Русские названия месяцев и дней недели** (`Пн`–`Вс`, `Январь`–`Декабрь`) прописаны явно в `DateUtils.kt` (не зависят от системной локали JVM/Windows).
- Подсветка выходных, быстрый ввод часов (`10`, `8`, `7`, `5` или любое дробное значение) и статусов:
  - **`В`** (`DAY_OFF`) — выходной
  - **`Б`** (`SICK`) — больничный
  - **`Н`** (`ABSENT`) — неявка
  - **`О`** (`VACATION`) — отпуск
- Расчёт начислений по **истории ставок (`rateHistory`)** на дату каждой смены (с откатом к текущей ставке в карточке сотрудника).
- Подсчёт **Часов**, **Начислено**, **Авансов**, **К выплате** и итоговой строки по бригаде.
- Переключатель **«Архив»**: показывает или скрывает исторические записи по удалённым/архивным `workerId`, не ломая базу.
- Кнопки прямо в шапке экрана:
  - **`Excel`** — выгружает таблицу **в том же виде, как на экране** в `tabel_zarplata_YYYY_MM.xlsx` (цвета, выходные, ставки, часы, начислено, авансы, к выплате, живые формулы `SUM(...)` и `Начислено - Авансы`, альбомная разметка под печать на 1 страницу по ширине).
  - **`Импорт`** — импортирует отметки из Excel обратно в табель (поддерживает оба формата: `tabel_zarplata_YYYY_MM.xlsx` и Android-овский `timesheet_YYYY_MM.xlsx`).

### 2. Сотрудники (`WorkersScreen`)
- Карточки сотрудников с поиском по ФИО, должности, телефону, SEP и заметкам.
- Фильтр **«Только активные»**.
- Полное редактирование: ФИО, должность, ставка (`zł/ч`), порядковый номер (`orderIndex`), телефон, год рождения, SEP (`hasSep`, `sepDetails`), размеры спецодежды (обувь, куртка, штаны), статус активности, заметки (жильё, IBAN, эмодзи, переводы строк).
- Удаление из активного списка **не уничтожает историю** (смены, авансы и ставки сохраняются в БД и в дампе JSON `v2`).

### 3. Авансы и выплаты (`AdvancesScreen`)
- Таблица авансов в `zł` с фильтрами по месяцу и сотруднику, счётчиком записей и общей суммой.
- Добавление, редактирование и удаление записей (дата `ДД.ММ.ГГГГ`, сумма, валюта, способ оплаты, комментарий).
- Кнопка **`Экспорт / Диск`** — диалог выгрузки в Excel:
  - выборка по **периоду** (*Все месяцы* / *Конкретный месяц* с `◄` `►` и быстрыми чипами доступных месяцев);
  - выборка по **работникам** (*Все сотрудники* / *Выбрать галочками*, включая архивных, кнопки «Всех» / «Снять»);
  - предпросмотр числа записей, итоговой суммы и имени файла (`avansy_2026_12.xlsx`, `avansy_2026_12_Ivan_Roik.xlsx`, `avansy_2026_12_3_rab.xlsx`, `avansy_all.xlsx`);
  - сохранение **`На ПК`** (с живой формулой `SUM(...)` в строке **ИТОГО**) или выгрузка/перезапись **`На Google Диск`** в папку `DreamHaus - Учёт Рабочих`.

### 4. История ставок (`RatesScreen`)
- Привязка часовой ставки к дате `effectiveFrom` (`ДД.ММ.ГГГГ`).
- Фильтр по сотруднику, опция одновременного обновления текущей ставки в карточке сотрудника.

### 5. Google Диск, Excel-отчёты и бэкапы (`SyncAndSettingsScreen`)
- **Локальная БД SQLite + страховочные снапшоты:** рабочая база хранится локально; перед любым импортом автоматически создаётся копия в `%LOCALAPPDATA%\DreamHausWorkerTracking\snapshots` (хранятся последние 10).
- **Полная совместимость с Android (`GoogleDriveSyncManager.kt`):**
  - папка на Google Диске: **`DreamHaus - Учёт Рабочих`**;
  - основной файл БД: **`dreamhaus_backup.json`**;
  - scope: **`https://www.googleapis.com/auth/drive.file`**;
  - перезапись существующего файла по `fileId` через `files().update(...)` без плодящихся дубликатов;
  - сохранение поля **`salaryPayments`** без потерь при обмене JSON между Android и Desktop;
  - **«Двусторонняя синхронизация»**: сравнивает `timestamp` локальной БД и облачного дампа (если в облаке новее — скачивает и восстанавливает; если совпадает — не перезаписывает; если локально новее — обновляет облачный файл);
  - отдельные кнопки **«Выгрузить»**, **«Загрузить»** (с проверкой конфликтов) и **«Проверить»**.
- **Поддержка всех 3 Android-совместимых Excel-отчётов** (локальный импорт/экспорт + выгрузка, скачивание в папку и импорт прямо с Google Диска):
  - `timesheet_YYYY_MM.xlsx` — двуязычный RU/PL табель (лист `Uchet - Obecnosc`, цвета и разметка как в Android-приложении);
  - `rejestr_pracownikow.xlsx` — реестр сотрудников (лист `Rejestr Pracownikow`);
  - `Buhgalteria_DreamHaus.xlsx` — сводная бухгалтерия за всё время + листы «Авансы», «Ставки» и «Выплаты ЗП».
- **Брендинг и логотип:** эмблема **DreamHaus** встроена в `.exe`, ярлыки и панель задач (`dreamhaus_icon.ico`, 16–256 px), иконку окна (`dreamhaus_icon.png`) и боковую панель (`MainWindowContent.kt`).

---

## Структура проекта

```text
├── build.gradle.kts
├── gradle.properties
├── settings.gradle.kts
├── dreamhaus_logo.jpg
├── .gitignore
└── src/main/
    ├── resources/
    │   ├── dreamhaus_icon.ico          # Иконка .exe / ярлыков / панели задач (16–256 px)
    │   ├── dreamhaus_icon.png          # Иконка окна и боковой панели
    │   └── dreamhaus_logo.png          # Полный логотип (512×512)
    ├── sqldelight/com/dreamhaus/tracking/db/
    │   └── DreamHaus.sq                # Схема SQLite и SQL-запросы
    └── kotlin/com/dreamhaus/tracking/
        ├── Main.kt                     # Точка входа, окно, иконка, org.sqlite.tmpdir
        ├── model/Models.kt             # Модели JSON v2, BackupV2 (с salaryPayments), статусы
        ├── data/
        │   ├── AppPaths.kt             # Пути в %LOCALAPPDATA%\DreamHausWorkerTracking
        │   ├── BackupCodec.kt          # Кодирование/декодирование JSON v2
        │   ├── DatabaseManager.kt      # Инициализация SQLite + WAL
        │   ├── DateUtils.kt            # Русские месяцы/дни недели, форматы дат и денег
        │   ├── PayrollCalculator.kt    # Расчёт часов, ставок на дату, авансов и архивных ID
        │   └── TrackingRepository.kt   # Репозиторий SQLDelight + автомиграция настроек Drive
        ├── drive/
        │   ├── DriveModels.kt
        │   └── GoogleDriveService.kt   # OAuth 2.0 Loopback, JSON v2 и бинарные .xlsx
        ├── excel/
        │   └── ExcelManager.kt         # Импорт/экспорт всех Excel-отчётов
        └── ui/
            ├── AppState.kt
            ├── Components.kt
            ├── FileDialogs.kt
            ├── MainWindowContent.kt
            ├── Theme.kt
            └── screens/
                ├── TimesheetScreen.kt
                ├── WorkersScreen.kt
                ├── AdvancesScreen.kt
                ├── RatesScreen.kt
                └── SyncAndSettingsScreen.kt
```

---

## Настройка Google Диска (для Android ↔ Desktop)

1. Откройте [Google Cloud Console](https://console.cloud.google.com/) и выберите **тот же проект**, что используется в Android-приложении (обязательно для scope `drive.file`).
2. Включите **Google Drive API**.
3. Перейдите в **APIs & Services → OAuth consent screen**: добавьте свой Google-аккаунт в **Test users** (если приложение в режиме Testing).
4. Перейдите в **APIs & Services → Credentials → Create Credentials → OAuth client ID** и выберите тип **Desktop app** (в скачанном JSON должен быть блок `"installed"` с `client_id` и `client_secret`).
5. В приложении откройте **«Диск и бэкап» → «Выбрать credentials.json»**, укажите скачанный файл и нажмите **«Войти в Google»**.

> Файл `credentials.json`, токены `google_tokens/`, локальная база `dreamhaus.db` и реальные таблицы Excel **никогда не должны попадать в Git** — они исключены в `.gitignore`.

---

## Запуск и сборка

В `gradle.properties` настроены:
- `org.gradle.java.home=C:\\Program Files\\Java\\jdk-21` (требуется JDK 17/21);
- `kotlin.compiler.execution.strategy=in-process`.

В `build.gradle.kts` подключены все необходимые JDK-модули для упакованного `.exe`:
- `java.sql`, `java.net.http`, `java.naming`, `java.xml`, `java.logging`, `jdk.xml.dom`, `jdk.httpserver`, `jdk.crypto.ec`, `jdk.localedata`, `jdk.naming.dns`, `jdk.unsupported`.

```powershell
# Запуск из исходников
gradle run --no-daemon

# Проверка компиляции и сборка JAR
gradle assemble --no-daemon -x verifyMainDreamHausDatabaseMigration

# Сборка установщика Windows (.exe / .msi)
gradle compileKotlin --no-daemon
gradle packageExe -x compileKotlin --no-daemon
gradle packageMsi -x compileKotlin --no-daemon
```

Готовый установщик сохраняется в:
`build-out\compose\binaries\main\exe\DreamHausTracking-1.0.5.exe`

---

## История изменений

- **v1.0.0** — базовое приложение на Kotlin + Compose for Desktop + SQLite/SQLDelight + JSON `v2` (табель, сотрудники, авансы, история ставок, архивные `workerId`, базовый OAuth Google Drive).
- **v1.0.1** — полная совместимость Google Drive с Android (`DreamHaus - Учёт Рабочих` / `dreamhaus_backup.json`, сохранение `salaryPayments`, двусторонняя синхронизация), поддержка 3 Android-совместимых Excel-отчётов (локально и через Диск), статусы `Н` (`ABSENT`) и `О` (`VACATION`), исправлен вход в Google в `.exe` (`jdk.httpserver`, `jdk.crypto.ec`, `java.logging`, `jdk.naming.dns`).
- **v1.0.2** — подключён логотип **DreamHaus** (`.ico` для `.exe`/ярлыков/панели задач, `.png` для окна и боковой панели).
- **v1.0.3** — добавлены кнопки **`Excel`** и **`Импорт`** прямо в шапку «Табель и расчёт зарплаты» (выгрузка в точном виде экрана `tabel_zarplata_YYYY_MM.xlsx` с формулами и печатной разметкой, импорт обоих форматов табеля).
- **v1.0.4** — явные русские дни недели (`Пн`–`Вс`) и месяцы (`Январь`–`Декабрь`) + `jdk.localedata`, добавлена выгрузка авансов в Excel (`avansy_*.xlsx`), синхронизирована `version` проекта.
- **v1.0.5** — добавлен диалог **`Экспорт / Диск`** в разделе «Авансы» с выборкой по месяцам и работникам (чекбоксы, включая архивных), предпросмотром суммы и выгрузкой **на ПК** или **на Google Диск**.

---

## Примечания по сборке на Windows

- В `build.gradle.kts` выходная папка временно перенаправлена в `build-out` (из-за системной блокировки старого файла в `build\`). После перезагрузки Windows и удаления `build\` строку `layout.buildDirectory.set(...)` можно убрать.
- Если Gradle сообщает о блокировке кэша (`Timeout waiting to lock ... Owner PID: ...`) или конфликте с фоновым демоном IDE (`vscode-gradle`), выполните `gradle --stop` и повторите команду с `--no-daemon`.
