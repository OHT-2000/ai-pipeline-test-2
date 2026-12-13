# Form standards

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval**
- Direction A (`Refined Marketplace`) approved 2026-12-13; baseline-4 is a candidate pending Product Owner approval.
- Owner: UX/UI & Frontend Expert; implementation uses React Hook Form + Zod, coordinated with the Tech Lead.

## 1. Layout

- One column, maximum 640 px for account/auth forms; listing and banner editors may use a two-column
  layout at ≥1024 px with the preview beside the fields.
- Labels sit above inputs. Placeholders are examples, never labels.
- Input, select, checkbox and control boundaries use `border-control` (>=3:1), not the decorative `border`
  token.
- Required fields are marked "Required" in text (not only an asterisk). Optional fields are marked
  "Optional" where the majority are required.
- Help text sits below the label and above the input; field errors replace help text in the same slot and
  are associated with the input.
- Primary submit is the last control in the form, aligned left on mobile and right on desktop. Secondary
  cancel is adjacent and visually quieter.

## 2. Validation timing

- Validate on blur for format rules and on submit for all rules.
- Do not show an error while the user is typing a value for the first time.
- Re-validate a field on change after it has an error, so the error clears as soon as it is fixed.
- Cross-field rules (auction window, price relationships, password confirmation) validate on submit and
  when either dependent field changes after first submit.
- Server errors always win over client messages for the same field; map the stable error code, not the
  server prose.

## 3. Error summary and focus

- On submit with errors, render an `ErrorSummary` at the top of the form with one link per error.
- Move focus to the summary; `aria-live="assertive"` announces "N errors need your attention".
- Each summary link moves focus to the field and selects its content where safe.
- A global error that is not field-specific appears in the summary and as an `Alert`; it does not move
  focus away from the summary.

## 4. Input behaviour

- Preserve all entered values after a failed submit, including after `409`, `422`, `429` and `5xx`.
- Disable the submit button and set `aria-busy` while a request is in flight; do not clear the form.
- Prevent double submission with a single-flight guard in the form controller.
- Use `autocomplete` tokens: `email`, `current-password`, `new-password`, `name`, `tel`, `postal-code`.
- Never use `type="number"` for money; use a text input with `inputmode="decimal"` and a money parser.
- Trim whitespace on blur for text fields; preserve internal spaces.

## 5. Field-specific standards

| Field | Rules |
|---|---|
| Email | `type="email"`, `autocomplete="email"`, lower-cased on submit, inline format error |
| Password | `PasswordInput`: `type="password"`, `autocomplete` correct token, show/hide control with accessible name, never log |
| Display name | 1–80 characters, required, no HTML |
| Phone | Optional, E.164 hint, `autocomplete="tel"`, never shown publicly unless contact sharing is on |
| City | Optional, 0–80 characters |
| Listing title | 5–120 characters, counter shown after 100, plain text |
| Description | 20–4000 characters, plain text, counter, no rich text editor |
| Price | Positive EUR amount, minor units, max 1 000 000.00, formatted on blur |
| Auction end | Date and time in the user's locale, submitted as UTC, min now + 1 h, max now + 30 days |
| Message body | 1–2000 characters, plain text, counter, Enter sends only with an explicit "Send" button |
| Comment body | 1–1000 characters, plain text, counter, no HTML; submit disabled while empty |
| Rating | 1–5 stars, required, radio group with visible labels; no free text |
| Image file | JPEG/PNG/WebP, ≤ 5 MiB, 400–6000 px, multipart upload with progress; no filename is trusted |
| Reason code | Required select with a plain-language label, not a raw enum |
| Alt text | 5–200 characters, required for banners, describes the image and campaign |
| Consent | Unchecked by default, required for terms/privacy, optional marketing/contact sharing |

## 6. Money and dates

- Display money as `1 234,56 €` using the `en` locale for the POC; always include the currency.
- Store and submit integer minor units. Never send a float.
- Show the order breakdown (item price, fee 0, total) and the label "Simulated payment".
- Dates and times display in the user's locale with an explicit time zone label; the API value is UTC.
- Auction countdowns show days/hours/minutes when > 1 hour and minutes/seconds when < 1 hour.

## 7. Consent and privacy forms

- Terms and privacy consent are required and unchecked by default; the submit button is enabled but the
  server rejects missing consent with `MARKETPLACE_CONSENT_REQUIRED` mapped to the consent fields.
- Marketing consent and contact-sharing consent are optional, unchecked by default, and separately
  explained. Contact sharing explains exactly which fields become public.
- Withdrawing marketing or contact-sharing consent takes effect immediately and does not require a
  confirmation dialog; the UI states the effect.
- Erasure is a destructive action with a confirmation dialog and an explicit 30-day grace explanation.

## 8. Copy

- Use plain language, sentence case, and the user's words ("Bid", "Buy now", "Publish listing").
- Error copy states what happened and what to do next; it never blames the user or exposes internals.
- Do not use "Please" repeatedly, exclamation marks, or vague "Something went wrong" without a recovery
  action and correlation id.
- Button labels are verbs; destructive buttons name the object and consequence.
