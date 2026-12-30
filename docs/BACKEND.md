# Supabase setup

Paisa CID works as a local casebook when both cloud settings are blank. The local casebook and each signed-in account have separate Room records. Signing in does not upload local-only entries.

## Connect a development project

1. Create a Supabase project. In the SQL Editor run [the ledger migration](../supabase/migrations/202612280001_paisa_ledger.sql) once as the database administrator. Alternatively, apply the same migration through your normal Supabase CLI workflow.
2. Enable the Data API for the `public` schema. Keep `paisa_internal` outside the exposed schemas.
3. Enable email and password sign-in and **Confirm email**. Add the exact redirect URL `paisacid://auth/callback` under Authentication → URL Configuration. Keep the default confirmation and recovery links based on `{{ .ConfirmationURL }}`. Configure [custom SMTP](https://supabase.com/docs/guides/auth/auth-smtp) for delivery to users outside the project team. The Android flow expects a link that returns a PKCE code.
4. Copy the HTTPS project URL and **publishable** key from the project’s Connect dialog into the root `local.properties` file. Preserve any Android SDK path already present. Environment variables of the same names take precedence.

   ```properties
   SUPABASE_URL=https://your-project-ref.supabase.co
   SUPABASE_PUBLISHABLE_KEY=sb_publishable_replace_with_project_key
   ```

5. Rebuild the app. Every APK contains its client settings. Keep database credentials, secret keys and service-role keys entirely off the client. The [publishable key](https://supabase.com/docs/guides/getting-started/api-keys) identifies the app. A signed-in user's access token authorizes ledger requests.

## Identity and recovery

The app uses the [Supabase Auth HTTP API](https://github.com/supabase/auth/blob/master/openapi.yaml). Signup, resend and password reset generate a new [PKCE verifier](https://supabase.com/docs/guides/auth/sessions/pkce-flow). Open the **latest email on the phone that requested it**. Another request replaces the previous verifier. The app accepts only an authorization code on the configured callback and exchanges it with the verifier. Opening a recovery link leads to password replacement before syncing resumes.

The session and pending verifier are encrypted separately with AES-GCM and a key in the [Android Keystore](https://developer.android.com/privacy-and-security/keystore). Both records reside in the app's no-backup directory. Network requests use HTTPS with redirects disabled. The client serializes [refresh token rotation](https://supabase.com/docs/guides/auth/sessions) and checks the expected owner before sending ledger requests. Explicit rejection of an expired or revoked refresh token requires signing in again. Temporary loss of connectivity leaves Room accessible.

Logout removes credentials on the device and attempts to revoke that session remotely. Offline logout cannot guarantee remote revocation. Room keeps the account's records and outstanding edits so that the same account can resume later. Clearing app storage or uninstalling removes all local data, including unsynced changes. Room uses app-private storage without separate database encryption.

## Synchronization contract

- `GET /rest/v1/paisa_ledger` returns only the signed-in user's rows through [row level security](https://supabase.com/docs/guides/database/postgres/row-level-security). The client filters by owner and requests revisions after its last committed cursor in ascending pages of up to 100.
- A transaction uses its UUID as the record key. A budget uses a calendar month such as `2026-11`. Every amount is a positive integer in paise. A deleted record retains its key, owner, mutation and revision while clearing its financial payload.
- `POST /rest/v1/rpc/paisa_apply` takes one `p_change` object. The authenticated caller has no direct write grants. A [restricted database function](https://supabase.com/docs/guides/database/functions) derives ownership from `auth.uid()`, rejects supplied owner IDs, and takes a [transaction lock](https://www.postgresql.org/docs/current/functions-admin.html#FUNCTIONS-ADVISORY-LOCKS) for that owner before allocating the next revision.
- A new key starts with base revision zero. A matching base updates the current row. A repeated mutation or stale base returns the existing server row without a second write. The local repository handles conflicts between different versions. Device clocks never determine the winner.
- Keep tombstones until every installation has a safe way to rebuild its cursor. A hard delete could allow an offline device to miss a deletion. Deleting a user from Supabase Auth cascades to their cloud ledger.

## Verification before deployment

Run `./gradlew :app:testDebugUnitTest --tests "com.paisacid.app.core.network.*"` for the authentication lifecycle and wire format tests. They use simulated HTTP and session storage. They do not require a live project or exercise the device Keystore.

Use a disposable project with two test accounts. Run [ledger.sql](../supabase/tests/ledger.sql) in the SQL Editor as the database administrator. It simulates the anonymous role and the two authenticated identities, checks isolation, validation, duplicates, conflict handling and tombstones, then rolls back. A successful run raises no exception.

On a phone, create an account and open the confirmation link. Sign out, request a reset, change the password and sign back in. Try replaying the link. It must fail. Add income, a budget and an expense. Open the same account on a second installation and check that they sync. Edit the expense offline on both devices and reconnect. Verify conflict resolution, deletion and that a second account sees none of the first account's records. Test offline logout and return to the original account before clearing any app data.
