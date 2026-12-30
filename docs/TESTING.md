# Verification guide

Use the wrapper in the project root. On Windows PowerShell replace `./gradlew` with `.\gradlew.bat`. Use a disposable emulator for instrumentation. Keep any real financial data off a test installation.

## Windows paths

On some Windows JDKs a non-ASCII workspace path can cause the Java launcher to misread the test classpath and report `ClassNotFoundException` for every suite. An ASCII checkout path is simplest. This PowerShell example gives the current project a temporary unused drive letter, leaving all files in place. Run it from the project root. Use a consistent path for consecutive Gradle tasks.

```powershell
if (Test-Path -LiteralPath P:\) { throw "Choose a free drive letter first" }
subst.exe P: $PWD.Path
if ($LASTEXITCODE -ne 0) { throw "Cannot map this directory" }
try {
    Push-Location P:\
    .\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
} finally {
    Pop-Location
    subst.exe P: /D
}
```

## Automated checks

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
./gradlew :app:connectedDebugAndroidTest
```

* The JVM suites cover balance changes, month boundaries, category ranking, zero baselines, budgets, validation, filtering, CSV, stale mutations, replay, auth and the cloud wire format. HTTP responses and token storage are simulated.
* Android tests exercise the Room transactions, account isolation and conflict UI. Compose tests cover form behavior and navigation. The end-to-end casebook test starts the real Activity and checks the reports after saving, editing and deleting a tagged expense. It runs only on an empty Android emulator with cloud configuration blank. Other environments skip that test.
* Reports are in `app/build/reports/tests/testDebugUnitTest`, `app/build/reports/lint-results-debug.html` and `app/build/reports/androidTests/connected/debug`. Use Android Studio’s test runner for individual failures.
* For database permissions, apply the migration in an isolated project and run [the SQL checks](../supabase/tests/ledger.sql). Follow [backend verification](BACKEND.md) for live authentication and two-device testing. A green JVM suite does not verify email delivery or a deployed database.

## Manual release checks

1. Launch with reduced motion and confirm the casebook opens directly. With animation enabled, skip the intro. Open the local casebook, confirm the empty state and try entering a negative expense or a fraction with three decimal places.
2. Add ₹10,000 as income and set a ₹1,000 budget. Save ₹799.99 as Food and ₹0.01 as Travel. Confirm the 80% alert. Add ₹200 as Bills and confirm the limit alert and ₹9,000 balance.
3. Move the Bills entry to the previous month. Verify that the balance stays ₹9,000 while the current month's spending falls to ₹800. Delete the entry, undo and check the result again. Repeat after restarting the app offline.
4. Read the reports using TalkBack. Inspect a daily bar using the progress adjustment. Test dark mode, large text, landscape, keyboard navigation, sound off, app motion off and Android's disabled animations setting.
5. Export a description containing commas, quotes and a newline. Verify column boundaries, paise precision and spreadsheet-safe handling of formula-like text. Cancel the picker and confirm no file was exported.
6. On a staging account, verify session restoration, queued writes, logout with pending changes, the cloud conflict prompt, a second account and sign-in after link expiry. Use a signed, minified build before rollout.

## Documentation screenshots

The optional `CasebookGallery` test requires an empty emulator and a debug build with both Supabase settings blank. It is skipped in ordinary test runs. It inserts synthetic data, captures seven screens and removes the sample entries and budget. The casebook must be empty before the test can start. Use a single disposable emulator and run these commands from the project root.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class com.paisacid.app.CasebookGallery -e captureGallery true com.paisacid.app.test/androidx.test.runner.AndroidJUnitRunner
adb exec-out run-as com.paisacid.app cat cache/gallery/home.png > home.png
```

Use a binary-safe shell such as Bash or PowerShell 7.4+ for image redirection. Other captures are named `welcome`, `history`, `entry`, `reports`, `budget` and `ivory`.
