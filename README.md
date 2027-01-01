# PAISA CID 🕵️

*Paisa gaya kahan? Hum pata lagayenge.*

An Android expense diary for Indian users. File an expense, trace spending by category and investigate where each rupee went. The illustrated detective, paper receipts and ink stamps are drawn directly in Compose.

<p>
  <img src="docs/screenshots/cloud.png" width="30%" alt="Create a PAISA CID account" />
  <img src="docs/screenshots/home.png" width="30%" alt="Home with sample transactions and monthly budget" />
  <img src="docs/screenshots/payer.png" width="30%" alt="A payer sees their own share and the receiving UPI ID" />
</p>

<details>
<summary>See device login, entries, reports, budgets, split payments and the light theme</summary>
<p>
  <img src="docs/screenshots/welcome.png" width="23%" alt="Register a device account" />
  <img src="docs/screenshots/login.png" width="23%" alt="Log in after registration" />
  <img src="docs/screenshots/entry.png" width="23%" alt="Expense receipt with eight categories and four payment methods" />
  <img src="docs/screenshots/history.png" width="23%" alt="History grouped by day" />
  <img src="docs/screenshots/budget.png" width="23%" alt="Budget progress dial" />
  <img src="docs/screenshots/reports.png" width="23%" alt="Category breakdown for the current month" />
  <img src="docs/screenshots/split.png" width="23%" alt="Live preview as you split ₹1,000 three ways" />
  <img src="docs/screenshots/people.png" width="23%" alt="Three exact parts assigned to saved recipients in Pay out" />
  <img src="docs/screenshots/qr.png" width="23%" alt="Sample payment QR for one share, with a Save QR button" />
  <img src="docs/screenshots/light.png" width="23%" alt="Dashboard in the optional light theme" />
</p>
</details>

Captured on an Android emulator using synthetic data. Never pay a sample QR. A new installation opens an empty casebook. The default midnight theme uses near-black backgrounds, indigo illustrations and cool blue accents. Switch themes in **Settings**.

## Open a casebook

**Cloud account** opens first when Supabase is configured. Create an account, verify your email on this phone and log in. Cloud accounts can exchange split requests and sync ledger entries. You can still record entries offline.

**Use device account** opens the local casebook, including records from earlier device-only versions. Install the update over the current app with the same signing key. Uninstalling deletes local records. Existing device users log in once after upgrading. New users create an account and then log in. This mode has one account per installation and no cloud backup, email verification or password reset.

The app remembers the last successful login across restarts. Use **Settings → Log out** on shared phones or to switch accounts. A revoked or expired cloud session can require a fresh login. Device and cloud casebooks stay separate.

## What you can do

| Screen | Actions |
| --- | --- |
| Home | Review your all-time balance, this month’s income and spending, today's expenses, leading category and remaining budget. |
| Add expense or money | Record INR to the paisa, choose a calendar date and add a note. Each expense has a category and payment method. Income has a source. |
| History | Search, filter by category and date, edit, delete and undo. |
| Split | Send each saved payer their own request, review incoming shares or pay out directly. Pay by QR or open a compatible UPI app. |
| Reports | Tap daily and monthly bars, compare months, inspect the category breakdown and read insights calculated from saved entries. |
| Budget | Set a monthly limit and get in-app warnings at 80% and 100%. |
| Settings | Switch themes, disable movement, enable sound, export CSV, manage your account and review sync conflicts. |

Saving an expense brings out the stamp **“EK AUR PAISE GYE 😭”**. The intro can be skipped. The app respects Android's disabled animations setting.

## Split & pay

### Request money from saved payers

1. Log in to a cloud account. In **Split → Collect → People → Add**, save the payer’s name, mobile number and PAISA CID login email. The verified email identifies their inbox. Their mobile number and name stay on this phone.
2. Enter the total, select 2–100 parts and enter the receiving UPI ID once. ₹100 split three ways gives ₹33.34, ₹33.33 and ₹33.33.
3. Tap **Create split → Assign payers**. Select people in order, check each email and amount, then tap **Assign & send**. Delivery uses the in-app inbox. If the connection fails, use **Retry delivery**. Repeating the same request does not create another share.
4. Each payer sees only their own share and the receiving UPI ID. The app checks at login, on return and every 30 seconds while active. Open **Split → Received requests** to refresh manually. It sends no push notification or automatic debit.
5. Check your receiving account before tapping **Mark received**. **Clear** cancels outstanding requests. It cannot reverse a transfer. To fix an incorrect assignment, clear the split and recreate only unpaid requests.

### Pay a share

1. Select **Review and pay**. Verify the request independently with the sender.
2. Choose **Pay by QR → Save QR**. Open your UPI app’s QR scanner and select the saved image if supported, or scan the code with another phone. Check the resolved name and amount before approving in the UPI app. Delete the saved image after use. Saved images can be scanned again even after a cancellation.
3. **Open UPI app** uses a [generic UPI intent](https://developers.google.com/pay/india/api/android/in-app-payments). Some apps decline personal transfers through this route. If that happens, check your UPI history. After a definite failure, choose **Failed or cancelled**, then retry with **Pay by QR**.
4. Leave pending payments under review. Choose **Mark as paid** only after checking a successful transaction. PAISA CID never asks for a UPI PIN or verifies bank settlement.

**Pay out** lets you divide your own payment among recipients on either account type. Assign saved recipients with UPI IDs or enter a UPI ID for a single part. After payment, **Notify by SMS** prepares a private draft for that recipient. Check and send it in your messaging app.

Each casebook keeps its directory and one active split on this phone. Editing a contact preserves past assignments. The split tracker is separate from the ledger. Record an expense separately to count it in your budget.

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

Leave both values in [local.properties.example](local.properties.example) empty for an offline-only build. For cloud accounts follow [backend setup](docs/BACKEND.md). Apply the [ledger](supabase/migrations/202612280001_paisa_ledger.sql) and [request](supabase/migrations/202612310002_paisa_requests.sql) migrations in order. Configure email delivery and the redirect, then supply `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` in your environment or ignored `local.properties`. Never supply a server secret. The APK includes the public client configuration.

Amounts are stored as integer paise. Room is the local source of truth. The app uses Android private storage and keeps session credentials encrypted with a Keystore key. Room has no separate database passphrase. CSV exports are plain text. Uninstalling removes unsynced and local-only data.

## Engineering guide

- [Architecture and lifecycle](docs/ARCHITECTURE.md)
- [Financial calculations, insights and synchronization](docs/DATA.md)
- [Supabase Auth, PostgreSQL and RLS](docs/BACKEND.md)
- [Unit tests, instrumentation, SQL checks and release checklist](docs/TESTING.md)
