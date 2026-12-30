# Architecture

## Boundaries

The Android project has one application module. Packages separate Compose, state, Room, Supabase transport and pure Kotlin calculations. The app does not require a server to start.

```text
MainActivity
  ├─ SessionModel ───── AuthClient ─── Supabase Auth
  │                       └────────── Android Keystore and no-backup files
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
| `feature` | Auth, transactions, dashboard, analytics, budget and settings UI. |

## Read and write paths

`SessionModel` collects the active account and switches the root content. A recovery session opens the password form. Local mode uses its own reserved owner. A separate `LedgerModel` per owner collects Room with a lifecycle-aware subscription. Room snapshots, selected report month and current local day are combined on a background dispatcher. The date refreshes on resume and every 30 seconds in the foreground. Changes never depend on a successful cloud read.

Editing starts with a snapshot. The repository validates it against the row in a Room transaction, and rejects stale changes. A successful local write triggers feedback and schedules synchronization. The high-priority visibility of the balance comes from the next Room snapshot. A transient snackbar can restore a recent deletion through a guarded tombstone write. The reporting pipeline reads the full ledger for a personal-scale history. If measured startup or memory costs grow, move grouped sums into indexed SQL and page the history independently.

## Synchronization lifecycle

Every authenticated account gets a network-constrained hourly worker, plus one-time work on login, edits and manual retries. Android controls exact execution times. A new immediate request replaces queued immediate work for that owner. A process-wide repository mutex serializes sync passes, while the Room outbox survives cancellation and process death. WorkManager backs off on transient failures, with periodic and manual passes available after the retry cap. A permanent API failure surfaces in Settings. Work input contains the owner ID only. The worker re-checks the active account and refuses recovery sessions. Sign-out preserves the offline outbox.

See [data and conflict rules](DATA.md) for revision order, acknowledgements and financial invariants. See [backend setup](BACKEND.md) for cloud permissions and callback configuration.

## Security and release review

* The app rejects cleartext network traffic. Only HTTPS project origins and publishable client keys are accepted by the build. Tokens are never put in WorkManager input or CSV. Passwords are excluded from saved form state.
* Room stores financial records in the Android app sandbox. Automatic backup and device transfer are excluded. This is logical account separation in one private database. A local casebook is accessible to anyone with access to this app on the unlocked device.
* Keep app signing material outside the project. Review RLS on a staging project and validate the recovery email redirects before public distribution. If adopting verified HTTPS App Links, change the manifest, callback validation, redirect allowlist and deployed domain association together.
* CSV export is an explicit Storage Access Framework write. It emits UTF-8, fixed-point INR, ISO dates and escaped user text. Values likely to be interpreted as spreadsheet formulas are prefixed with an apostrophe. Store exports privately.
* The UI uses a skippable intro and an 890 ms save reaction. The in-app animation setting and Android's disabled-animator state turn off custom movement. The optional sound is Android's built-in click and respects device settings.
