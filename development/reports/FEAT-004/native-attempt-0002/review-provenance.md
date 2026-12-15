# FEAT-004 r6 review provenance

- Candidate: `125398d3e5c2f305d45f1f9db43ff5f338d624f8`
- Candidate fingerprint: `bbff418d2a77054f9abffdfec6a12bca9579ade46fd727ac7fbc1a5abe40dfff`
- Baseline: `marketplace-v2-baseline-4` revision r6, fingerprint `0e27f31e4db5cfda0b9ac979ff79dc91d884f359fd2f4ea448a74af88ae2e35a`.
- Baseline amendment: Product Owner approved moving DB-007 `category` to FEAT-004/V003 and leaving only the category seed in FEAT-005/V004.
- Code is unchanged from `0962bb8`; the candidate commit adds the approved specification and AGENTS.md updates.
- Frontend checks were rerun for this candidate and pass: lint, typecheck, unit tests, dependency audit, build, and 27 Playwright tests.
- Backend check logs are reused from the code-identical `0962bb8` candidate because this sandbox has no JDK/Maven/Docker.
- Independent reviews are rerun against this r6 candidate; reports will be written beside this file.
