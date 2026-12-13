# Interaction patterns

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval**
- Direction A (`Refined Marketplace`) approved 2026-12-13; baseline-4 is a candidate pending Product Owner approval.
- Owner: UX/UI & Frontend Expert. These patterns apply to every UI feature and are verified by the UX/UI
  Expert in VISUAL_REVIEW.

## 1. Loading

- Initial page load: skeleton blocks that match the final layout, not a full-page spinner. Announce
  "Loading" once with `aria-live="polite"`; do not announce every skeleton.
- In-page action: the triggering control shows a busy state and keeps its label; unrelated content stays
  interactive only when it cannot cause a conflicting write.
- Long lists and tables: show a skeleton for the first page and a subtle inline progress indicator for
  subsequent pages.
- Timeouts: after 10 seconds show "Still loading…" with a retry action; after 30 seconds show the
  dependency-unavailable state.

## 2. Empty and no-results

| Context | Message | Action |
|---|---|---|
| Catalog with no listings | "No listings yet." | "Be the first to sell" (login/register) |
| Catalog with filters and no matches | "No listings match these filters." | "Clear filters" |
| Seller workspace with no listings | "You have not created a listing yet." | "Create a listing" |
| Orders with none | "No orders yet." | "Browse the catalog" |
| Inquiries with none | "No conversations yet." | "Browse the catalog" |
| Moderation queue empty | "No open reports." | none |
| Metrics with no data | "No data for this period." | change date range |
| Banner slot empty | render nothing, not an empty box | none |

Empty states use an icon, a short heading and one action. They never blame the user.

## 3. Success

- Use a toast for a completed background or short action ("Listing published", "Message sent").
- Use an inline success alert for a state change that the user must see in context (payment captured,
  receipt confirmed).
- Move focus to the success message only when the action removed the triggering control; otherwise keep
  focus and announce politely.
- The success state must show the resulting state (e.g. "PAID — payment simulated") rather than only
  "Success".

## 4. Field and global failures

- Field errors are inline, associated with the input via `aria-describedby`, and summarised in an
  `ErrorSummary` at the top of the form when the form is submitted.
- On submit failure, focus moves to the error summary; each summary item links to its field.
- Global errors (dependency down, unknown code, 409 conflict without a field) render an `Alert` above the
  form with a safe message, the correlation id, and a retry action when retry is safe.
- Preserve user input after a validation or conflict failure. Never clear a form because a request failed.
- Do not use a toast for a field-level or persistent error.

## 5. Permissions

- `401` (no valid session): attempt one refresh; if it fails, clear client auth state and redirect to login
  with `returnTo`.
- `403` (capability or ownership): render `NoAccessPage` or an inline "You do not have permission" alert;
  never redirect and never reveal whether the resource exists.
- `404` for a hidden resource: render `NotFoundPage`; do not distinguish "does not exist" from "hidden
  from you".
- Role-gated navigation is hidden, but the server remains the control.

## 6. Offline and dependency failure

- `503 MARKETPLACE_DEPENDENCY_UNAVAILABLE`: persistent banner "The service is temporarily unavailable.
  Your changes were not saved." with a retry action. Retry only the failed request, not the whole page.
- Network error before a response: treat as retryable for reads; for writes, explain that the result is
  unknown and offer a safe reload before retrying. Never silently retry a bid, order or payment.
- `429`: show the retry delay from `Retry-After`; disable the action until then; do not auto-retry writes.

## 7. Destructive actions

- Archiving a listing, deleting a draft, hiding a listing, suspending a user, deleting a banner and
  requesting erasure require a confirmation dialog.
- The dialog names the object, states the consequence, and uses a danger button with a specific verb
  ("Archive listing", "Suspend user", "Request erasure"), not "OK".
- Cancel is the initial focus. The dialog is not dismissible by clicking the backdrop for irreversible
  actions.
- After success, show the new state and remove the action from the page.

## 8. Unsaved changes

- Navigating away from a dirty listing editor, banner editor or profile form opens a confirmation dialog:
  "Discard unsaved changes?" with "Keep editing" and "Discard".
- The browser `beforeunload` prompt is used only for dirty forms; it is not used for read-only pages.
- Autosave is not used for money or publication actions.

## 9. Auction-specific behaviour

- The bid panel shows current high bid, minimum next bid, bid count and a static end time plus a live
  countdown. The countdown never drives layout changes.
- On a successful bid, update the panel from the response, announce "Bid accepted" politely, and keep focus
  on the bid amount for a possible next bid.
- On `409 MARKETPLACE_BID_TOO_LOW` or `MARKETPLACE_BID_OUTBID`, show the new minimum/current high from
  `meta`, keep the entered amount for editing, and focus the amount field.
- When the auction closes, disable bidding and buy-now and show the final state; do not show a stale
  "Place bid" button.
- Live updates use the listing SSE stream (`bid`, `closed`) and update the panel without a full reload.
  If the stream errors, show "Reconnecting" and poll the detail endpoint every 15 seconds; pause polling
  when the tab is hidden. The REST snapshot wins over any out-of-order event.
- A `closed` event disables the bid form immediately and announces the outcome politely; the detail
  refetch confirms the final state.

## 10. Ratings

- The listing card and detail show the average and count as stars plus text ("4.6 out of 5, 18 ratings");
  with no ratings, show "No ratings yet" rather than zero stars.
- The rating form appears on a `COMPLETED` order for its buyer only, once. Stars are a labelled radio group;
  submit is disabled until a star is chosen.
- Success replaces the form with the submitted score and a confirmation. A duplicate or not-allowed
  response keeps the order page and explains why; it never silently discards the score.

## 11. Comments

- Comments appear below the listing description with a count. Anonymous readers see the list and a
  "Log in to comment" action; authenticated users see the composer.
- Submit is disabled while empty; the counter turns warning at 900 and error above 1000. On success, the
  new comment appears at the end and focus moves to it.
- Authors see "Delete" on their own comments; moderators see a moderation action that opens a reason dialog.
  Deletion removes the comment from the list and announces "Comment deleted"; it is a soft delete, so the
  copy says "hidden", not "permanently erased".
- `429 MARKETPLACE_RATE_LIMITED` keeps the draft and shows when the user may post again.

## 12. Session and theme

- Session expiry is handled by one refresh attempt, then a single redirect to login. No refresh loops.
- Theme choice applies immediately, persists locally, and does not require a server call.
- Logout clears client state, navigates home, and announces "Signed out".

## 13. Responsive action bars

- A sticky bid/pay/save bar is allowed only when it contains the screen's primary action and does not
  cover the footer, the comment composer, a focused input or a validation summary.
- On mobile, the bar respects `env(safe-area-inset-bottom)` and moves with the visual viewport when the
  keyboard opens; if collision cannot be avoided, hide the bar while the keyboard is open and restore it on
  close.
- The bar has a visible top border or shadow separation; it never overlays a dialog or drawer.
- At 320 px, the bar's primary label may wrap but must not truncate the action verb or amount.
- A sticky bar is not used on auth, account, privacy or admin table pages.
