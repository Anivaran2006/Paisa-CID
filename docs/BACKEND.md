# Supabase setup

PAISA CID 1.4 supports one device account when both cloud settings are blank. With both settings configured, new installations default to a cloud account. **Use device account** still opens the local sign-in flow. Each account has separate Room records. Device entries stay on the phone. Collecting from other accounts requires the cloud connection.

## Connect a development project

1. In a Supabase project, apply [the ledger migration](../supabase/migrations/202612280001_paisa_ledger.sql) first and [the request migration](../supabase/migrations/202612310002_paisa_requests.sql) second. Run each once as the database administrator in the SQL Editor or through your Supabase CLI workflow. An existing ledger deployment needs only the second migration.
2. Enable the Data API for the `public` schema. Keep `paisa_internal` outside the exposed schemas.
3. Enable email and password sign-in and **Confirm email**. Add the exact redirect URL `paisacid://auth/callback` under Authentication → URL Configuration. Keep the default confirmation and recovery links based on `{{ .ConfirmationURL }}`. Configure [custom SMTP](https://supabase.com/docs/guides/auth/auth-smtp) for delivery to users outside the project team. The Android flow expects a link that returns a PKCE code.
4. Copy the HTTPS project URL and **publishable** key from the project’s Connect dialog into the root `local.properties` file. Preserve any Android SDK path already present. Environment variables of the same names take precedence.

   ```properties
   SUPABASE_URL=https://your-project-ref.supabase.co
   SUPABASE_PUBLISHABLE_KEY=sb_publishable_replace_with_project_key
   ```

5. Rebuild the app. Every APK contains its client settings. Keep database credentials, secret keys and service-role keys entirely off the client. The [publishable key](https://supabase.com/docs/guides/getting-started/api-keys) identifies the app. The signed-in user's access token authorizes ledger and split requests.

## Identity and recovery

The app uses the [Supabase Auth HTTP API](https://github.com/supabase/auth/blob/master/openapi.yaml). Signup, resend and password reset generate a new [PKCE verifier](https://supabase.com/docs/guides/auth/sessions/pkce-flow). Open the **latest email on the phone that requested it**. Another request replaces the previous verifier. The app accepts only an authorization code on the configured callback and exchanges it with the verifier. Opening a recovery link leads to password replacement before syncing resumes.

After verification the user logs in explicitly. The app restores the cloud session across restarts. It encrypts the session and pending verifier separately with AES-GCM and a key in the [Android Keystore](https://developer.android.com/privacy-and-security/keystore). Both records reside in the app's no-backup directory. Network requests use HTTPS with redirects disabled. The client serializes [refresh token rotation](https://supabase.com/docs/guides/auth/sessions) and checks the expected owner before sending ledger and payment requests. Explicit rejection of an expired or revoked refresh token requires signing in again. Temporary loss of connectivity leaves the local ledger accessible.

Cloud logout removes the local session and attempts to revoke it remotely. Offline logout cannot guarantee remote revocation. A device login persists separately until logout, which clears its signed-in flag and keeps the password verifier. Room keeps the account's records and outstanding edits for the next login. Clearing app storage or uninstalling removes all local data, including unsynced changes. Room uses app-private storage without separate database encryption.

## Ledger synchronization

- `GET /rest/v1/paisa_ledger` returns only the signed-in user's rows through [row level security](https://supabase.com/docs/guides/database/postgres/row-level-security). The client filters by owner and requests revisions after its last committed cursor in ascending pages of up to 100.
- A transaction uses its UUID as the record key. A budget uses a calendar month such as `2026-11`. Every amount is a positive integer in paise. A deleted record retains its key, owner, mutation and revision while clearing its financial payload.
- `POST /rest/v1/rpc/paisa_apply` takes one `p_change` object. The authenticated caller has no direct write grants. A [restricted database function](https://supabase.com/docs/guides/database/functions) derives ownership from `auth.uid()`, rejects supplied owner IDs, and takes a [transaction lock](https://www.postgresql.org/docs/current/functions-admin.html#FUNCTIONS-ADVISORY-LOCKS) for that owner before allocating the next revision.
- A new key starts with base revision zero. A matching base updates the current row. A repeated mutation or stale base returns the existing server row without a second write. The local repository handles conflicts between different versions. Device clocks never determine the winner.
- Keep tombstones until every installation has a safe way to rebuild its cursor. A hard delete could allow an offline device to miss a deletion. Deleting a user from Supabase Auth cascades to their cloud ledger.

## Collection requests

The app calls the following functions with `POST /rest/v1/rpc/<function>`. Only authenticated clients have execution grants. The public wrappers call private functions that derive the actor from `auth.uid()`. The request tables in `paisa_internal` have row level security enabled and no direct client grants.

| Function | Arguments | Behavior |
| --- | --- | --- |
| `paisa_request_split` | `p_plan`, `p_receiver`, `p_parts` | A verified organizer publishes a plan UUID, one receiving UPI ID and assigned parts. Each part contains only `id`, `index`, `paise` and `email`. |
| `paisa_my_requests` | `{}` | Binds unclaimed shares to the first matching verified account and returns that payer's outstanding `id`, `index`, `paise` and `receiver`. The server checks both the bound account ID and the current verified email. |
| `paisa_report_paid` | `p_id` | The assigned payer reports payment. The share leaves the outstanding inbox on the next fetch. The organizer must still check the bank record. |
| `paisa_finish_request` | `p_id` | Only the organizer can confirm receipt and close the request. |
| `paisa_cancel_split` | `p_plan` | Only the organizer can cancel the plan. A tombstone prevents late retries from reopening it. Existing transfers are unaffected. |

Each plan accepts up to 100 parts with distinct payer emails, excluding the organizer's own address. Each organizer can publish up to 1,000 new parts per rolling 24 hours. The app derives a stable part UUID from the plan UUID and part number. **Retry delivery** repeats the same assignments without creating duplicates. The contact directory, names, phone numbers and payers' personal UPI IDs stay on the phone.

An assignment can precede signup. Delivery happens inside **Received requests** on login, resume and foreground refresh. SMTP handles account verification and recovery. There is no background push, automatic SMS or bank debit. The payer approves a transfer separately in a UPI app. PAISA CID has no bank settlement feed.

## Verification before deployment

Run `./gradlew :app:testDebugUnitTest --tests "com.paisacid.app.core.network.*"` for the authentication lifecycle and wire format tests. They use simulated HTTP and session storage. They do not require a live project or exercise the device Keystore.

After both migrations, use a disposable project. Run [ledger.sql](../supabase/tests/ledger.sql) with two test accounts and [requests.sql](../supabase/tests/requests.sql) as the database administrator. The request suite creates temporary identities to exercise verified ownership, isolation, retries, reporting and cancellation. Each script rolls back and raises no exception on success.

On a phone, create an account and open the confirmation link. Log in with the registered password. Sign out, request a reset, change the password and sign back in. Try replaying the link. It must fail. Add income, a budget and an expense. Open the same account on a second installation and check that they sync. Edit the expense offline on both devices and reconnect. Verify conflict resolution, deletion and that a second account sees none of the first account's records. Test offline logout and return to the original account before clearing any app data.

Force-stop and reopen the app after a device login and again after a cloud login. Each should restore its account until logout. With a verified test organizer and two verified test payers, use **Collect** and **Assign & send**. Retry delivery and verify that each payer sees exactly one matching share. Check the QR destination and amount without authorizing a real transfer. Exercise cancellation and refresh both inboxes.
