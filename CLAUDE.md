# СЕС Облік — Android-додаток для сонячної станції на інверторі Deye

Kotlin + Jetpack Compose, minSdk 26, targetSdk 34, пакет `ua.deyesolar`. Дані беруться з Deye Cloud OpenAPI. Додаток показує вироблене, спожите, продане й куплене за день і за місяць, а також гроші за тарифами: продаж за зеленим тарифом, купівлю окремо за нічним і денним. Публічний репозиторій `dzuba1987/ses-oblik`, локальна папка `~/my_projects/Deya-Monitoring`. Опис для користувачів — у `README.md`.

## Код (`app/src/main/java/ua/deyesolar/`)

- `data/DeyeApi.kt` — клієнт OpenAPI на HttpURLConnection і org.json, без сторонніх залежностей.
  - Токен: `POST /account/token?appId=` з тілом `{appSecret, email, password = sha256 hex}`. На HTTP 401 або коді `2101019` клієнт логіниться заново і один раз повторює запит.
  - Відповіді без обгортки `data`: поля лежать поруч із `success`/`code`/`msg`. Числа можуть приходити рядками (`num()`).
  - `/station/history`: granularity 2 — денні підсумки (`endAt` не включається, до 31 дня); granularity 1 — 5-хвилинні кадри з `timeStamp` і `purchasePower`.
- `data/Energy.kt` — чиста логіка, покрита юніт-тестами.
  - `hourlyProfile` інтегрує `purchasePower` у 24 погодинні кошики (Вт·год). Пропуск між кадрами рахується не довше 15 хв, останній кадр — 5 хв, інтервал на межі години ділиться між двома годинами.
  - `nightShare`, `money` (тип `Money`), `parseTimestamp` (секунди, мілісекунди або ISO).
- `data/Prefs.kt` — SharedPreferences: тарифи, сервер, App ID/Secret, email, **лише SHA-256 пароля**, токен, станція і кеш погодинних профілів завершених днів (`profile_<дата>`; порожній рядок означає, що кадрів у Deye немає).
- `ui/AppViewModel.kt` — `UiState` зберігає тільки сирі кВт·год і профілі. Гроші рахуються в UI з поточних тарифів, тому зміна цін чи нічних годин нічого не перезавантажує. Через це кешуються погодинні кошики, а не готова нічна частка. Запити до API йдуть по одному (`Mutex`).
- `data/Updater.kt` — самооновлення з GitHub Releases (`api.github.com/repos/dzuba1987/ses-oblik/releases/latest`, без токена). Порівняння версій `isNewer`, завантаження в `cache/updates/` зі звіркою SHA-256 з поля `digest` асету, встановлення через `FileProvider` (`${applicationId}.updates`) і системний інсталятор. Потрібен `REQUEST_INSTALL_PACKAGES`; без дозволу відкривається екран «Встановлення невідомих додатків», а `AppViewModel.onResume()` продовжує встановлення після повернення. Автоперевірка раз на 6 год (`Prefs.lastUpdateCheck`). Назва репо вшита в додаток (`Updater.REPO`), тому репо краще не перейменовувати, бо встановлені версії перевірятимуть стару адресу.
- `ui/UpdateViews.kt` — плашка оновлення на «Сьогодні» й картка в Налаштуваннях.
- `ui/TodayScreen.kt`, `ui/FlowDiagram.kt` (анімовані потоки беруть потужності з `/station/latest`), `ui/MonthScreen.kt` (графік на Canvas, тап по дню), `ui/SettingsScreen.kt`, `ui/Theme.kt` (палітра та українське форматування: `money()` дає «+48,63 ₴»).

## Збірка, тести, реліз

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
./gradlew testDebugUnitTest assembleRelease   # APK: app/build/outputs/apk/release/app-release.apk
```

- SDK: `local.properties` → `sdk.dir=/opt/homebrew/share/android-commandlinetools` (файл не в git).
- Версія береться з `-PappVersion` (так робить CI), а без нього — з файлу `VERSION`. `versionCode = major*1000 + minor`.
- Підпис: `release.keystore` (alias `deye`) і пароль з `keystore.properties` локально або з `KEYSTORE_PASSWORD` у CI. Обидва файли в `.gitignore`, у GitHub вони лежать як секрети `KEYSTORE_BASE64` і `KEYSTORE_PASSWORD`. **Якщо ключ загубиться, оновлення не стануть поверх встановленої версії.** Без ключа збірка підписується debug-ключем.
- R8 увімкнено (`isMinifyEnabled`), APK важить близько 1 МБ. Після змін перевіряйте саме release-збірку на емуляторі.
- **Кожен push у `main` публікує реліз** (`.github/workflows/release.yml`): тести, підписаний APK, тег `vX.Y` з +1 до останнього. Релізу не буде лише тоді, коли змінено тільки `README.md`, `CLAUDE.md`, `.gitignore` або `tools/**`. Пушити тільки на явну команду користувача.

## Перевірка без справжньої станції

Самооновлення: зберіть `assembleRelease -PappVersion=1.0` (той самий ключ), поставте на емулятор — додаток знайде новіший реліз на GitHub і пройде весь шлях до системного «Update».

`python3 tools/mock_deye.py` піднімає імітацію API на `:8765`; перший `/station/list` навмисно віддає `2101019`. У **debug**-збірці (`src/debug` дозволяє cleartext лише до `10.0.2.2`) вкажіть «Сервер API» `http://10.0.2.2:8765/v1.0` і пароль `test`. Емулятор телефона: AVD `evtest`.

## Не перевірено на справжньому Deye

Імена полів у `/station/latest` (`generationPower`, `consumptionPower`, `gridPower` = продаж, `purchasePower`, `chargePower`, `dischargePower`) і назва масиву кадрів granularity 1 (`stationDataItems`) взяті з документації. Якщо справжня відповідь інша, правити треба в `DeyeApi.latest()` / `samples()`.
