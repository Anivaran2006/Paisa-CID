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
* Android tests exercise Room transactions, account isolation and conflict UI. The casebook test launches the real Activity on an empty Android emulator, switches to device mode if necessary, creates an account, logs in, edits and deletes an expense and logs out. Session tests check that reopening device storage restores a login and that logout clears it.
* Split tests cover paise allocation, recipient syntax, mobile normalization, account isolation, concurrency and upgrades through Room schema 4. Compose tests check selection order, organizer and payer views, cancellations, a missing UPI app and SMS drafts. The QR tests encode a share, decode its PNG and check the exact amount and receiver. All recipients and payment handoffs are synthetic.
* Reports are in `app/build/reports/tests/testDebugUnitTest`, `app/build/reports/lint-results-debug.html` and `app/build/reports/androidTests/connected/debug`. Use Android Studio’s test runner for individual failures.
* In a disposable database, apply both migrations in order and run the [ledger](../supabase/tests/ledger.sql) and [request](../supabase/tests/requests.sql) checks. Follow [backend verification](BACKEND.md) for email and two-device testing. The JVM tests use fake accounts and transport.

## Manual release checks

1. Launch a clean install. Create a device account and check that the password field clears before login. Confirm a wrong password leaves the ledger locked. Log in, confirm the empty state and try entering a negative expense or a fraction with three decimal places.
2. Add ₹10,000 as income and set a ₹1,000 budget. Save ₹799.99 as Food and ₹0.01 as Travel. Confirm the 80% alert. Add ₹200 as Bills and confirm the limit alert and ₹9,000 balance.
3. Move the Bills entry to the previous month. Verify that the balance stays ₹9,000 while the current month's spending falls to ₹800. Delete the entry, undo and check the result again. Repeat after restarting the app offline.
4. Read the reports using TalkBack. Inspect a daily bar using the progress adjustment. Test dark mode, large text, landscape, keyboard navigation, sound off, app motion off and Android's disabled animations setting.
5. Export a description containing commas, quotes and a newline. Verify column boundaries, paise precision and spreadsheet-safe handling of formula-like text. Cancel the picker and confirm no file was exported.
6. On a staging account, verify session restoration, queued writes, logout with pending changes, the cloud conflict prompt, a second account and sign-in after link expiry. Use a signed, minified build before rollout.
7. On an emulator with a test UPI handler, split ₹100 into three parts. Choose part two and enter a test ID. Check the request contains ₹33.33. Cancel and restart. Verify the part stays under review, the payment screen stays closed and no ledger entry appears. Confirm the cancellation to allow a retry. Never authorize a real transfer as part of this check.

8. Assign two shares to different verified test accounts. Log in on the second phone and confirm that only its assigned amount and receiver appear. Verify the organizer cannot pay from the collection screen. Open the QR, withdraw the request from the organizer’s phone and refresh the payer inbox. The QR must disappear and the review controls must remain available.
9. Sign in, close the app, force-stop it and reopen it offline. Verify the same casebook is restored. Log out and repeat. The app should now require a password.

## Documentation screenshots

The optional `CasebookGallery` test requires an empty debug emulator without an active session. It is skipped in ordinary test runs. It uses the device account path even in configured builds and removes the synthetic account, entries, budget, split and people after capture. Run these commands with a single disposable emulator connected.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class com.paisacid.app.CasebookGallery -e captureGallery true com.paisacid.app.test/androidx.test.runner.AndroidJUnitRunner
adb exec-out run-as com.paisacid.app cat cache/gallery/home.png > home.png
```

Use a binary-safe shell such as Bash or PowerShell 7.4+ for image redirection. Other captures are named `welcome`, `login`, `history`, `entry`, `reports`, `budget`, `split`, `people`, `qr` and `light`. Configured builds also capture `cloud`. To capture a simulated payer’s private inbox, run the separate delivery test.

```sh
adb shell am instrument -w -e class com.paisacid.app.feature.split.RequestDeliveryTest -e captureGallery true com.paisacid.app.test/androidx.test.runner.AndroidJUnitRunner
adb exec-out run-as com.paisacid.app cat cache/gallery/payer.png > payer.png
```
