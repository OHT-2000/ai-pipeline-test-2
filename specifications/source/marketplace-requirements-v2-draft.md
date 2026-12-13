# Original business input — marketplace requirements (v2 draft)

Provenance: transcribed verbatim from the `business-specification.md` DRAFT that shipped in the
`ai-pipeline-test-2` starter commit `15ebfaa` ("init agents"). It is the richer v2 business brief and is
treated as source `SRC-2`. The requirement text below is unmodified, including original spelling. Pipeline
annotations appear only in this header block.

Source label: `SRC-2` (marketplace v2 draft, received 2026-12-13)
Status: original input, not an approved specification.
Relationship to `SRC-1`: `SRC-1` is the earlier, shorter brief. `SRC-2` is the current v2 input and takes
precedence where the two differ; differences and ambiguities are recorded in
`specifications/decisions/open-questions.md` and `specifications/decisions/assumptions.md`.

---

# business-specification

DRAFT — populate from source and specialist work. Not approved or implementation-ready.



The goal is to make a web market place in which the user can place products on sale or on auction.

The tech stack should be JAVA for the API, PostgreSQL for data persistence and React TS for frontend

to keep in line with the companies preferred tech stack.



FUNCTIONAL

* user registration, login and log out using secure session cookies and modern security standards
* EU GDPR and personal data protections standards
* Product should have an image, title, description, price, rating
* Auction should have a visible product and the bids of all users, show user aliases not their e-mail or other private information
* Product on sale should have the seller contact data visible, direct messaging via the app or if the seller approves phone number or email
* Search products by category, name (title), date posted, price range
* RBAC with admin, moderator, seller roles
* To be a seller user has to be registered
* Telemetry and logging (personal and sensitive data should not be logged)
* Marketing module allowing banners to be placed on criteria of date range or total clicks
* Frontend should be responsive, modern web front with good UX practices implemented
* Errors should be user friendly
* Don't implement email integration
* Don't implement sele API integration
* Moderators should be able to ban users and delete comments
* Admins appoint moderators and have full access (they can't change the products on sale or auction data)
* Auctions have a time limit and a ticker on the frontend
* Live bids should be handled in real time (events)
* light and dark mode







NON-FUNCTINAL

* Result pattern, predictable errors and validations should be used via the Result pattern and Exceptions for exceptional cases
* GlobalExceptionHandler and RateLimiting
* Problem details standard for sending errors to the frontend
* Modular monolith design with SpringModulith
* Security and data integrity considerations
* Every dependency should be checked for know vulnerability  before implementation
* Use modern ORMs and code first approach
* Use DTO object, the database model should never be sent to the frontend
* Images stored on the drive with the path in the database
* Docker for deployment

---

## Addendum — commit `ab032a7` ("specs change")

Provenance: verbatim delta added by the Product Owner in commit `ab032a7` on 2026-12-13. It amends the
functional and non-functional lists above; where the two differ, this addendum takes precedence.

FUNCTIONAL (amended lines)

* Product should have multiple images a title, description, price, rating
* Images should be presented as thumbnails, opened full size only on click

NON-FUNCTINAL (added lines)

* The code should be human readable and implement DRY-
* Prefer composition over deep inheritance
* Prefer interface based dependency injection with defined lifetime scopes
