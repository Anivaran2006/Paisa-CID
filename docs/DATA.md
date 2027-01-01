# Casebook data and calculations

## Local ownership

The app observes an immutable `Ledger` through `LedgerRepository.observe(owner)`. Each Room query includes the owner. The composite primary key combines the owner with either a transaction UUID or an ISO budget month. An account's pull cursor is also scoped to that owner. The device account uses the reserved owner `local` to retain older local entries. The sync path rejects that owner. Cloud sign-in does not copy device transactions.

Room stores the database in Android app-private storage. The ledger has no additional application-level database encryption. Signing out leaves the owner's offline changes on the device for the next sign-in to that account. Clearing app storage or uninstalling removes local-only and unsynced changes. Exported CSV files are readable by anyone with access to their destination.

## Splits and saved people

Room keeps each owner's split records separate from the ledger. Recording a payment or receipt never creates a ledger entry. These three tables have distinct lifetimes.

| Room table | Contents and ownership |
| --- | --- |
| `split_recipients` | The owner's saved people, keyed by owner and person ID. Normalized Indian mobile numbers are unique per owner. **Pay out** uses a saved UPI ID. **Collect** uses the payer's account email. |
| `split_parts` | One active plan per owner on this installation. Each part stores its amount in paise, status, destination and a snapshot of the assigned person. Editing or removing a saved person leaves existing assignments intact. An empty `collectTo` identifies a payout. A collection uses one UPI ID for every part. |
| `payment_requests` | The payer's local copy of each received share, keyed by owner and request UUID. Duplicate deliveries preserve the first amount, receiver and local review state. A fresh server check is required before starting payment. |

The organizer's directory and active plan stay on the creating installation. **Assign & send** publishes only the plan UUID, receiving UPI ID and each assigned part's UUID, number, amount and normalized payer email. A phone number alone cannot route a cloud request. The backend binds each share to a verified account and returns only that payer's shares. Clearing an assigned collection marks the server plan as cancelled. The stored assignments remain in the database. See [collection requests](BACKEND.md#collection-requests) for the server contract.

A saved QR image contains the receiving UPI ID and exact amount. Anyone with access to the file can read it. Clearing a split leaves exported images and completed bank transfers untouched.

## Amounts and dates

* Amounts and monthly limits range from one paisa through ₹99,99,99,999.99. The parser accepts ordinary decimal rupees and Indian digit grouping. It rejects excess fractional digits, floating-point notation, zero and negative values. Storage, transfer and totals use integer paise.
* Only an entry's kind determines its sign. An expense needs a category and payment method. Income needs a source of up to 80 Unicode code points. Notes allow 500. Validation runs at the repository boundary as well as in the form.
* An entry date is a local calendar day stored as ISO text. It survives time-zone changes without shifting days. The editor accepts 1 January 1900 through the current local day. Remote validation allows other devices to be ahead on the calendar.
* All-time balance equals all income less all expense amounts. Monthly income, spending and category rankings use the selected month. Today's spending uses the local day passed to `summarize`. Zero-filled daily series handle leap years, and the six-month series crosses year boundaries.
* Budget remaining may be negative. The near-limit alert starts at the first whole paisa reaching 80%. The reached alert starts at 100%. An unset limit has no alerts.

## Evidence behind the insights

`domain/Summary.kt` calculates summaries in a single pass over visible entries. Editing, removing or restoring a transaction changes the next snapshot. Insights quote actual totals and suppress claims of a unique winner on category ties. Current-month percentage comparisons use the same numbered days in each month, bounded by the shorter month. Historical comparisons use complete months. A zero baseline suppresses percentage comparisons. A category comparison highlights the largest absolute rupee change among categories represented in both periods. Display percentages round half-up to one decimal place. A change too small to show at that precision is reported in rupees.

Future anomaly detection, classification suggestions or forecasts can consume the same immutable snapshot in a separate domain component. Establish a minimum sample size and evaluate on held-out data before surfacing model output. Forecasts need chronological evaluation against a simple baseline. The current implementation makes no predictions and transmits no transactions to an external model.

## Offline ledger changes and synchronization

1. A single Room transaction writes the new value, a fresh mutation UUID and the pending flag. Repeated offline changes to a key coalesce. Deletes retain a tombstone without the original payload. Undo restores the same UUID. An optional expected snapshot rejects stale editor saves and deletes.
2. A sync pass pulls changes first, recovering server acknowledgements lost on an earlier attempt. Pages must arrive in strictly increasing revision order. Applying a page and advancing its owner cursor share a Room transaction. Invalid pages roll back. The client keeps requesting pages until it receives an empty one.
3. Each upload persists the attempted mutation before network I/O. The PostgreSQL RPC compares the last known revision with the current server revision. Replaying an accepted mutation cannot duplicate the transaction. The server serializes writes per owner. Device wall clocks never determine the winning edit.
4. Acknowledgements are matched against the latest Room state. An edit made during upload remains pending on the acknowledged revision. Equal payloads converge. Tombstones block stale rows from resurrecting entries. A push response never advances the pull cursor. A second pull captures intervening writes.
5. Divergent versions pause that record. Settings shows both versions, including deletion markers, and asks for confirmation per record. Keeping the phone copy queues a new mutation against the observed remote revision. Choosing the cloud copy replaces the pending local value. A decision is rejected if either version changed during review.

Network I/O runs outside database transactions. A failed request leaves the durable pending state available for WorkManager retries. Conflicts remain part of the pending count and do not prevent other records from syncing.

## Maintenance

Room schemas 1 through 4 are exported in [app/schemas](../app/schemas). The 3 → 4 auto-migration adds nullable email fields to saved people and assigned copies, sets `collectTo` to an empty string for existing payouts and creates `payment_requests`. Existing plans keep their destinations and review status. The builder has no destructive migration fallback. See [backend setup](BACKEND.md) for the two PostgreSQL migrations, permissions and verification.

The JVM suites `FinanceTest` and `SynchronizationTest` exercise the calculations and reconciliation rules. The Android suite `LedgerRepositoryTest` uses in-memory Room and a fake paged server to verify account boundaries, interrupted writes, stale updates, conflicts, deletes and transactional rollback. `ConflictPanelTest` checks that an incoming version invalidates a pending deletion confirmation.
