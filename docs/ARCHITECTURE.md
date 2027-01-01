# Architecture

## Boundaries

The Android project has one application module. Packages separate Compose, state, Room, Supabase transport and pure Kotlin calculations. The app does not require a server to start.

```text
MainActivity
  ├─ SessionModel ───── DeviceAccount (device session)
  │                 └─ AuthClient ─── Supabase Auth
  │                       └────────── Android Keystore and no-backup files
  ├─ SplitModel ─────── SplitRepository ⇄ Room
  │                 └─ SupabasePayments ⇄ AuthClient ⇄ request RPCs
  └─ LedgerModel ────── LedgerRepository ⇄ Room
       ↑       ↑               ↑
       │    summarize()        │
       │                       │
  Compose screens         SyncWorker ⇄ CloudClient ⇄ PostgREST and owner-checked RPC
```

| Area | Responsibilities |
| --- | --- |
| Application root | `CasebookApp` owns one lazy service graph. `MainActivity` routes callbacks, selects the account and manages navigation, insets, motion and one-shot feedback. |
| `core/design` | Day and night palettes, typography, stationery, custom Canvas artwork, receipt animation and confetti. |
| `core/model` | Immutable entries, income or expense kind, categories, payment types, conflict previews and ledger snapshots. |
| `core/database` | Room schema, type conversion, owner-scoped DAO and cursor persistence. |
| `core/network` | Session lifecycle, encrypted credentials, validated HTTPS client, Supabase REST codec. |
| `data` | Repository writes, durable outbox, pull and push orchestration, conflict decisions and CSV serialization. |
| `domain` | Integer money, date-based summaries, deterministic insights, validation and reconciliation rules. |
| `feature` | Auth, transactions, dashboard, split payments, analytics, budget and settings UI. |

## Account entry

Registration leads to an explicit password login. With cloud settings present, the sign-in screen offers a choice between cloud and device accounts. Without them, the app supports a single device account. A restored cloud session takes precedence at startup.

`DeviceAccount` stores the local email, a random salt and a [PBKDF2-HMAC-SHA256 verifier](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) with 600,000 iterations in an atomic, no-backup file. A successful login persists a signed-in flag in that file across restarts. Logout removes the flag and preserves the account. Older account records require one password login after upgrading. A previous guest flag never unlocks the casebook. The first person to register on an upgraded phone takes responsibility for any previously unprotected local ledger.

Cloud registration and successful email verification return to login. `AuthClient` restores the encrypted session from the no-backup directory and refreshes tokens as needed. Logout or rejection of the refresh token requires a new login. A verified recovery session opens the password form and cannot access the ledger or payment requests until the password changes.

## Read and write paths

`SessionModel` collects the active account and switches the root content. A recovery session opens the password form. Local mode uses its own reserved owner. A separate `LedgerModel` per owner collects Room with a lifecycle-aware subscription. Room snapshots, selected report month and current local day are combined on a background dispatcher. The date refreshes on resume and every 30 seconds in the foreground. Changes never depend on a successful cloud read.

Editing starts with a snapshot. The repository validates it against the row in a Room transaction, and rejects stale changes. A successful local write triggers feedback and schedules synchronization. The high-priority visibility of the balance comes from the next Room snapshot. A transient snackbar can restore a recent deletion through a guarded tombstone write. The reporting pipeline reads the full ledger for a personal-scale history. If measured startup or memory costs grow, move grouped sums into indexed SQL and page the history independently.

## Split payments

Each casebook keeps a single active plan on the device. Integer division assigns one extra paisa to each of the first remainder parts. Room version 2 added `split_parts` and version 3 added `split_recipients`. Assignment copies saved people into parts in selection order, so later directory edits cannot redirect a payment. Version 4 adds account emails, a shared collection destination and an owner-scoped `payment_requests` inbox.

### Collect

The organizer enters one receiving UPI ID and chooses saved people with distinct account emails. **Assign & send** commits the assignments in Room and immediately publishes them through `SupabasePayments`. **Retry delivery** reuses the same request IDs if the response is lost. An assigned collection part cannot be reassigned or paid from the organizer's plan. Clearing an assigned collection cancels its cloud requests before removing the local plan.

Each verified payer receives only their own shares. The app fetches requests when the signed-in screen resumes and about every 30 seconds while active. A pending count appears in navigation. The inbox opens once when requests are pending and Home is visible with no editor open. Starting a payment requires an online check that the exact request is still outstanding. A payer's **Mark as paid** suppresses the outstanding request across devices. The organizer separately checks the bank record and chooses **Mark received**.

### Pay out

The user pays a part directly to an entered UPI ID or to the assigned recipient's saved UPI ID. For an assigned part marked PAID, **Notify by SMS** opens [Android’s messaging intent](https://developer.android.com/guide/components/intents-common#Messaging) with a normalized Indian number, name, part number and amount. The user sends the draft. The app has no contacts or SMS permission and receives no delivery confirmation.

### UPI and QR

For either flow, a Room transaction changes the selected part from OPEN to REVIEW before payment starts. One item can await review in the payout plan and one in the inbox. Both **Open UPI app** and **Pay by QR** use the same [UPI URI](https://developers.google.com/pay/india/api/android/in-app-payments) with the receiving ID as address and display hint, the exact decimal amount and INR. ZXing generates the QR locally. A payer can scan it from another phone or save a PNG through Android's file picker and import it in a compatible UPI scanner. Provider support varies.

The payer should confirm the request with the sender and check the resolved recipient and amount in the UPI app. PAISA CID never asks for a UPI PIN. A missing intent handler releases the part. REVIEW survives restarts on the current device. Another installation can still see the same outstanding request until it is reported, confirmed or cancelled. Check transaction history before switching devices, marking success or choosing **Failed or cancelled**. Pending or uncertain results should stay in review. Displaying a QR, returning from a UPI app or resuming the activity never settles a payment or retries a transfer.

## Ledger synchronization lifecycle

Every authenticated cloud account gets a network-constrained hourly worker, plus one-time work on login, edits and manual retries. Android controls exact execution times. A new immediate request replaces queued immediate work for that owner. A process-wide repository mutex serializes sync passes, while the Room outbox survives cancellation and process death. WorkManager backs off on transient failures, with periodic and manual passes available after the retry cap. A permanent API failure surfaces in Settings. Work input contains the owner ID only. The worker re-checks the active account and refuses recovery sessions. Sign-out preserves the offline outbox.

See [data and conflict rules](DATA.md) for revision order, acknowledgements and financial invariants. See [backend setup](BACKEND.md) for cloud permissions and callback configuration.

## Security and release review

* The app rejects cleartext network traffic. Only HTTPS project origins and publishable client keys are accepted by the build. Tokens are never put in WorkManager input or CSV. Passwords are excluded from saved form state.
* Room stores financial records in the Android app sandbox. Automatic backup and device transfer are excluded. This is logical account separation in one private database. Log out before sharing an unlocked device.
* Keep app signing material outside the project. Review RLS on a staging project and validate the recovery email redirects before public distribution. If adopting verified HTTPS App Links, change the manifest, callback validation, redirect allowlist and deployed domain association together.
* CSV export is an explicit Storage Access Framework write. It emits UTF-8, fixed-point INR, ISO dates and escaped user text. Values likely to be interpreted as spreadsheet formulas are prefixed with an apostrophe. Store exports privately.
* The UI uses a skippable intro and an 890 ms save reaction. The in-app animation setting and Android's disabled-animator state turn off custom movement. The optional sound is Android's built-in click and respects device settings.
