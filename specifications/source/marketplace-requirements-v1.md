# Original business input — marketplace requirements (v1)

Provenance: received as the initial business brief. The requirement text below is
reproduced verbatim, including original spelling, from the brief supplied for this
project. Pipeline annotations are only in this header block; the requirement text
itself is unmodified.

Source label: `SRC-1` (marketplace brief, received 2026-12-11)
Status: original input, not an approved specification.

---

The goal of this project is to create a marketplace app where user can place their products on sale.

Preferred tech stack is modern JAVA for backend, React TS for frontend and PostreSQL for data persistence   to keep in line with the organisation

existing tech stack.



Functional requirements



* picture upload
* product description
* product price
* contact details
* telemetry metrics
* login, logout, authentication and authorization
* buyer can be anonymous or logged in
* bidding system for products
* basic marketing web banner module
* RBAC with roles - Admin, moderator, user each user can be both the buyer and a seller
* Initial implementation mimics the monetary transactions (i.e. no payment API integration)



Non functional requirements

* personal data security in accordance of EU GDPR guidelines
* performance
* human readable code
* DRY principle
* prefer composition over deep inheritance
* Result pattern for predictable errors, exceptions for exceptional error
