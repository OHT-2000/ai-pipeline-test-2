# Review contract v2
All review reports: `feature_id`, `reviewer`, `candidate_sha256`, `verdict`, `findings`. Reviewer IDs: code-reviewer, qa-reviewer, ux-ui-expert. Candidate SHA supplied by runner or native helper; do not invent. Verdict pass/fail/blocked. Findings severity critical/blocker/major/minor/suggestion, location, evidence, impact, remediation; code findings also id. All blocking severities fail regardless of verdict.

Code report adds `checks`: exactly correctness, architecture, security, data_integrity, performance, maintainability, tests, regression; each {id,status,evidence}. `pass` required except data_integrity/performance can be `not_applicable` with rationale. QA adds `acceptance`: exactly all AC IDs, {id,status,evidence}, all pass. UX adds acceptance exactly UX ACs, checks exactly visual, responsive, interactions, error_handling, accessibility, console, all pass; screenshots [{path,viewport,scenario,observation}], repo-relative actual nonempty PNG/JPEG/WebP in same attempt folder, desktop and mobile both required. Real visual inspection required; file presence alone cannot prove it. Report evidence specific, observable, no placeholder. Failure/blocked may list missing evidence. `candidate_sha256` binds reports to exact review candidate, not an assertion of independence.

Example code report shape (not actual result):
```json
{"feature_id":"FEAT-001","reviewer":"code-reviewer","candidate_sha256":"<supplied sha>","verdict":"fail","checks":[{"id":"correctness","status":"fail","evidence":"Specific observed behavior"}],"findings":[{"id":"CR-001","severity":"major","location":"path:line","evidence":"Observed defect","impact":"Concrete consequence","remediation":"Required change"}]}
```
Read role skills for the full rubric. All gates rerun after any change. Never alter code in reviewer session. Runner checks report structure, file presence and fingerprint, not accuracy of reviewer judgments. Use independent sessions and isolated trusted workspaces.
