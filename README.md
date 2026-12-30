# PAISA CID 🕵️

*Paisa gaya kahan? Hum pata lagayenge.*

An Android expense diary for Indian users. File an expense, trace spending by category and investigate where each rupee went. The illustrated detective, paper receipts and ink stamps are drawn directly in Compose.

<p>
  <img src="docs/screenshots/welcome.png" width="30%" alt="Gold-embossed cover of the local casebook" />
  <img src="docs/screenshots/home.png" width="30%" alt="Home with sample transactions and monthly budget" />
  <img src="docs/screenshots/reports.png" width="30%" alt="Category breakdown for the current month" />
</p>

<details>
<summary>See transaction entry, history, the budget dial and the ivory theme</summary>
<p>
  <img src="docs/screenshots/entry.png" width="23%" alt="Expense receipt with eight categories and four payment methods" />
  <img src="docs/screenshots/history.png" width="23%" alt="History grouped by day" />
  <img src="docs/screenshots/budget.png" width="23%" alt="Budget progress dial" />
  <img src="docs/screenshots/ivory.png" width="23%" alt="Dashboard in the alternate ivory theme" />
</p>
</details>

Captured on an Android 15 emulator using synthetic transactions. A new installation opens an empty casebook. The dark green theme is the default. Switch to ivory in **Settings**.

## Open a casebook

**Local mode** works on the first launch without credentials. Choose **Open local casebook** to save entries on this device. Anyone able to open the app can access this casebook. Closing it leaves the records in place.

**Account mode** adds email verification, password recovery and Supabase sync. Follow [backend setup](docs/BACKEND.md), then rebuild. After signing in, enter transactions offline. Pending changes stay on the device through logout and resume with the same account. Guest records never upload automatically.

## What you can do

| Screen | Actions |
| --- | --- |
| Home | Review your all-time balance, this month’s income and spending, today's expenses, leading category and remaining budget. |
| Add expense or money | Record INR to the paisa, choose a calendar date and add a note. Each expense has a category and payment method. Income has a source. |
| History | Search, filter by category and date, edit, delete and undo. |
| Reports | Tap daily and monthly bars, compare months, inspect the category breakdown and read insights calculated from saved entries. |
| Budget | Set a monthly limit and get in-app warnings at 80% and 100%. |
| Settings | Switch themes, disable movement, enable sound, export CSV, manage your account and review sync conflicts. |

Saving an expense brings out the stamp **“EK AUR PAISE GYE 😭”**. The intro can be skipped. The app respects Android's disabled animations setting.

## Build the app

Use Android Studio with the Android SDK Platform 36, Build Tools 35.0.0 and JDK 17 or 21. The minimum device version is Android 8.0 (API 26). Open the repository root and sync Gradle. Studio can create `local.properties` with `sdk.dir`. For command-line builds set `ANDROID_HOME` to your SDK and `JAVA_HOME` to your JDK.

The wrapper pins Gradle 8.14.9 with a distribution checksum. The project uses [Android Gradle Plugin 8.11.1](https://developer.android.com/build/releases/agp-8-11-0-release-notes), [Kotlin 2.2.20](https://kotlinlang.org/docs/gradle-configure-project.html), the matching Compose compiler, [KSP 2.2.20-2.0.3](https://github.com/google/ksp/releases/tag/2.2.20-2.0.3), [Compose BOM 2025.10.01](https://developer.android.com/develop/ui/compose/bom), [Room 2.8.4](https://developer.android.com/jetpack/androidx/releases/room) and [WorkManager 2.11.0](https://developer.android.com/jetpack/androidx/releases/work).

Run on macOS or Linux with the following commands.

```sh
./gradlew :app:assembleDebug
./gradlew :app:installDebug
```

On Windows, use PowerShell. For non-ASCII workspace paths see [Windows test setup](docs/TESTING.md#windows-paths).

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:installDebug
```

Installation requires an emulator or an authorized Android device. The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. For a production build, run `:app:assembleRelease` for the unsigned, minified APK. In Android Studio use **Build → Generate Signed Bundle / APK** and keep your signing key and passwords outside the repository.

## Configure the cloud

Leave both values in [local.properties.example](local.properties.example) empty for an offline-only build. To enable accounts, apply the [migration](supabase/migrations/202612280001_paisa_ledger.sql), configure the redirect and supply `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` as environment variables or in your ignored `local.properties`. Never supply a server secret. The APK includes the public client configuration.

Amounts are stored as integer paise. Room is the local source of truth. The app uses Android private storage and keeps session credentials encrypted with a Keystore key. Room has no separate database passphrase. CSV exports are plain text. Uninstalling removes unsynced and local-only data.

## Engineering guide

- [Architecture and lifecycle](docs/ARCHITECTURE.md)
- [Financial calculations, insights and synchronization](docs/DATA.md)
- [Supabase Auth, PostgreSQL and RLS](docs/BACKEND.md)
- [Unit tests, instrumentation, SQL checks and release checklist](docs/TESTING.md)
