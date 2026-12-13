# OpenHands v2.1 — svi promptovi na jednom mjestu

Za redoslijed i parametre pogledaj README.md u katalogu. Kopiraj samo željeni prompt, ne cijeli dokument.

## 00-preflight — Preflight — provjera okruženja

Kada: Prije prve konverzacije, nakon nadogradnje ili promjene modela.
Parametri: —

```text
Act as Software PM. Read AGENTS.md, the shared protocol, README-OPENHANDS.md and pipeline/native-development.md.
Perform a read-only capability and repository preflight. Confirm repository root, current branch, Git status, existing project instructions and source inputs. Identify existing baseline and state format, without initializing or migrating state. Inspect the actual delegation tool and list available named specialists; verify that distinct reviewer sessions can really be invoked. Check Python, relevant build/test tools, browser automation and vision capabilities. Use safe synthetic data and non-destructive probes only. If a capability cannot be tested, mark it unverified; do not infer availability from files alone.
If a plan exists, run python pipeline/runner/pipeline.py validate and report the actual result (a blocked starter placeholder is not an approved baseline). Identify missing prerequisites, approvals and the recommended next prompt. Do not edit project code, specs, state, install software, launch development or expose secrets.
```

## 01-specify — SPECIFY — novi projekt

Kada: Za novi projekt s poslovnom specifikacijom u specifications/source/.
Parametri: —

```text
SPECIFY
Act as Software PM. Read AGENTS.md, the shared protocol, PM skill and all source documents in specifications/source/.
Preserve source traceability and distinguish confirmed rules, proposed decisions and open questions. Delegate to BA, UX/UI Expert in DESIGN mode for UI scope, Solution Architect, Database Expert where storage applies, Tech Lead and QA for testability. Coordinate conflicting specialist outputs and obtain actual deliverables; do not claim independent delegation if unavailable. Ask only blocking business questions. No invented rules.
Write canonical business, architecture, data, interface and UX artifacts plus complete vertical-slice feature specifications and development/development-plan.json using schema_version 2. Include stable AC IDs, explicit ui_required, UX acceptance IDs for UI features, trusted executable checks, dependencies and readiness. Use the actual templates and preserve approved constraints. Run python pipeline/runner/pipeline.py validate; report its result and unresolved blockers. Return an approval summary naming the baseline and artifacts. Do not implement application code or initialize execution state. Stop for Product Owner approval.
```

## 02-clarify-business — Razjašnjenje poslovnih pravila

Kada: Kad BA ili PM prijavi otvorena poslovna pitanja.
Parametri: —

```text
Act as Software PM and coordinate the BA. Read the source, draft specs and specifications/decisions/open-questions.md if present. Group unresolved questions by decision and affected feature/rule IDs. Distinguish business policy decisions from technical decisions owned by specialists. For each blocking business decision, explain the impact and present reasonable alternatives with tradeoffs and a recommendation, clearly labelled as a proposal. Do not silently select material business policy. Identify work that can proceed independently. Return a concise decision list for me to answer; do not modify approved artifacts or application code.
```

## 03-design — DESIGN — UX/UI baseline

Kada: Nakon BA analize ili kao prijedlog dizajna postojećeg UI-ja.
Parametri: —

```text
Act as Software PM and delegate DESIGN to ux-ui-expert. Read BA flows, domain requirements, target users, current application and any brand constraints. If style direction is unspecified, propose a small number of coherent directions and select a recommended proposal with rationale, not assumed approval.
Produce a concrete UX design proposal: information architecture, screen inventory, task flows, responsive layouts, typography, spacing, semantic colors/tokens, component patterns, form behavior, accessibility, error mapping and recovery, loading/empty/success states, and UI-specific acceptance criteria and browser scenarios. Use the canonical specifications/ux-ui/ artifact names for a new unapproved baseline; for an existing approved baseline, save proposals separately in development/reports/design/ until approval. Coordinate feasibility with Solution Architect and Tech Lead. Identify shared design-system prerequisites. Avoid generic decoration and arbitrary component duplication. Do not implement application code or replace approved design. Stop for approval.
```

## 04-spec-quality — Specification readiness review

Kada: Prije odobrenja razvojnog plana.
Parametri: —

```text
Act as Software PM. Inspect actual canonical artifacts and every feature spec against source documents, the shared protocol, pipeline/templates/feature.md and development-plan.schema.json. Obtain specialist corrections and QA testability review where available. Verify business rules, permissions, negative paths, contracts, data integrity, migration order, UX/error states, acceptance ID coverage, project-specific checks and dependency DAG. For UI work verify canonical design references, explicit ui_required=true and nonempty ux_acceptance_ids contained in acceptance_ids. Identify contradictions, orphan requirements and unapproved assumptions. Run python pipeline/runner/pipeline.py validate and distinguish structural validity from semantic readiness. Report ready/blocked features, exact baseline ID and approval requirements. Do not alter approved baseline, implement code or mark features done. Stop for approval.
```

## 05-approve-baseline — Odobrenje baselinea

Kada: Tek nakon stvarnog pregleda i prihvaćanja navedene verzije.
Parametri: [BASELINE_ID]

```text
I approve specification baseline [BASELINE_ID] for development, limited to its reviewed scope and explicitly ready features. Read the actual plan and verify the baseline ID matches my approval. Record the approval provenance, approved revision/commit or fingerprints and any known blockers, using the existing pipeline conventions. Run plan validation and verify that approved specification content and trusted check commands are unchanged. If approval does not match the current version or material questions remain for an affected feature, stop and request clarification. Do not approve blocked features by implication. Do not start implementation, reset existing state or push/merge/deploy. Report the first eligible feature and the appropriate execution mode.
```

## 06-develop — DEVELOP — jedan feature

Kada: Nakon odobrenja; standardni OpenHands Cloud razvoj.
Parametri: —

```text
DEVELOP
Act as Software PM. Read AGENTS.md, the shared protocol and pipeline/native-development.md. Confirm the approved v2 baseline, authorized working branch, actual independent subagents and persisted native checkpoint. Validate the plan. Select the next eligible ready feature by dependencies, priority then ID; do not bypass blockers.
Delegate implementation to coding-agent. Run all approved checks and obtain independent code-reviewer, qa-reviewer and, if ui_required=true, ux-ui-expert VISUAL_REVIEW on the same candidate SHA. For UI, launch the application with safe fixtures, inspect actual desktop and mobile screenshots, verify error/recovery states and UX acceptance IDs. Verify reports with the native helper. Any modification invalidates earlier reviews; retry all checks and reviews on the new candidate within the default three total attempts. If required tools or evidence are unavailable, block rather than guess. Persist actual implementation, logs, reports and native checkpoint following the existing workflow; commit only if authorized. Do not mix runner state, change approved specs, weaken checks or deploy. Stop after one feature or blocker and report the next eligible feature.
```

## 07-develop-feature — DEVELOP — konkretan feature

Kada: Kad želiš provjeriti ili odabrati određeni feature bez preskakanja redoslijeda.
Parametri: [FEATURE_ID]

```text
DEVELOP
Requested feature: [FEATURE_ID]. Act as Software PM and follow pipeline/native-development.md. Validate approved baseline and current state. Confirm the requested feature is the next eligible feature under the dependency/priority/ID policy. If it is not, report the actual next eligible feature and reason; do not override the plan or start different work without my instruction. If eligible, implement exactly this feature with the Coding Agent, approved checks, independent Code Review and QA and mandatory UX visual review for UI impact. All evidence must bind to the same candidate SHA. Follow bounded retries and persist native state. Stop after this feature or a blocker. No changes to approved specs, state shortcuts, push or deployment.
```

## 08-progress — Status & next feature

Kada: Između iteracija; read-only pregled stanja.
Parametri: —

```text
Act as Software PM. Read the approved plan, actual execution state and report evidence. Determine whether native or external runner mode is active; never merge their state implicitly. In runner mode use python pipeline/runner/pipeline.py status and next if state exists. In native mode inspect development/native-progress.json and actual reports. Verify baseline identity, dependency satisfaction and evidence provenance; distinguish spec readiness from implementation completion. Report counts and feature IDs for done, eligible, waiting, running and blocked, exact reasons, unresolved decisions and next action. Do not infer completion from an agent message or test success alone. Do not change any files, reset state or implement.
```

## 09-resume — DEVELOP — nastavak nakon prekida

Kada: Nakon prekida konverzacije ili sandboxa.
Parametri: —

```text
Act as Software PM. Read AGENTS.md and the active execution workflow. Inspect approved baseline, Git state, last persisted checkpoint, attempt directories, candidate fingerprints and incomplete evidence. Identify any uncommitted changes, interrupted attempt and possible conflicts with user changes. Do not delete, revert or overwrite work; do not mark a feature done from a partial report. If native mode has a clean recoverable checkpoint, resume the one-feature DEVELOP workflow with fresh required checks/reviews for the actual candidate, preserving prior attempts and the retry budget. If the checkpoint or candidate cannot be reconciled, stop with an explicit recovery proposal. For external runner mode report the exact existing state and proposed supported recovery command; do not reset without separate authorization. Stop after one feature or blocker.
```

## 10-recover-blocked — Oporavak blokiranog featurea

Kada: Nakon neuspjelih testova, iscrpljenih pokušaja ili nedostupnih alata.
Parametri: [FEATURE_ID]

```text
Act as Software PM. Investigate blocked feature [FEATURE_ID] using the active baseline, actual code/diff, failure logs, checks and review reports. Classify the blocker: business decision, environment/capability, specification defect or implementation defect. Delegate targeted analysis to the responsible specialist as available. Propose the smallest corrective action and verification steps. Do not modify approved specs, discard user changes, reset retry counters or mark done. If a baseline change is necessary, propose change control. For a runtime blocked/interrupted ready feature in external runner mode, report the supported reset command with a meaningful reason, and require explicit authorization before running it. For native mode preserve historical evidence and propose a new authorized attempt only after the cause is resolved. Stop for approval.
```

## 11-ux-audit — UX_AUDIT — audit postojeće aplikacije

Kada: Za loš dizajn, validacije, poruke grešaka i neujednačen UI.
Parametri: —

```text
UX_AUDIT
Act as Software PM. Delegate to ux-ui-expert in UX_AUDIT mode. Launch the existing application using safe synthetic fixtures and a non-production environment. Inventory routes/screens and primary user journeys. Audit visual hierarchy, typography, spacing, navigation, component consistency, form validation, backend error mapping and recovery, loading/empty/success/permission states, desktop/mobile responsiveness, keyboard navigation, focus, contrast and accessibility. Exercise actual workflows and failure scenarios without modifying business data. Capture and visually inspect real desktop/mobile screenshots and record route, viewport, scenario and observation. If browser or vision is unavailable, mark the visual portion unverified; do not invent evidence.
Save findings with severity, user impact, evidence, and proposed UX acceptance criteria in development/reports/ux-audit/. Propose coherent design system and dependency-ordered remediation features. Preserve working backend and approved specifications. Do not change application code. Stop for Product Owner approval.
```

## 12-code-audit — CODE_AUDIT — globalni code review

Kada: Za tehnički dug, sigurnost, arhitekturu i regresije cijelog repozitorija.
Parametri: —

```text
CODE_AUDIT
Act as Software PM and delegate to independent code-reviewer. Inspect the repository, approved specifications, architecture and engineering standards. Cover correctness, architecture, security, data integrity/concurrency, performance, maintainability, tests and regression. Identify duplicated business logic, unnecessary complexity, unbounded resources, insecure defaults, migration hazards, weak assertions, placeholders and incomplete behavior. Distinguish observed defects from hypotheses; include file/line where verified, evidence, impact, severity, recommended remediation and verification. Use safe local checks only when authorized; never attack external services or expose secrets.
Write a prioritized report and remediation proposal in development/reports/code-audit/. Identify cross-feature patterns and positive existing practices worth retaining. Do not rewrite code, modify approved specs or claim tests not run. Stop for approval.
```

## 13-remediation-plan — PM konsolidacija audita

Kada: Nakon UX_AUDIT i/ili CODE_AUDIT; za postojeću aplikaciju.
Parametri: —

```text
Act as Software PM. Read actual UX_AUDIT and CODE_AUDIT reports, existing specs, plan, history and repository. Distinguish verified findings, unverified risks and optional improvements. Deduplicate findings and map to stable feature, rule and acceptance IDs. Coordinate BA, UX/UI Expert, Architect, Database Expert when applicable, Tech Lead and QA to produce a focused remediation proposal with dependency-ordered vertical slices. Preserve functioning backend and approved business behavior; do not broaden scope into a rewrite. Include shared design-system/error-handling foundations only when justified, regression checks, explicit ui_required and UX acceptance IDs. If migrating from v1, follow pipeline/UPGRADE-v2.md; preserve old state/reports as historical evidence, do not claim old features passed v2 gates.
Prepare a proposed v2 baseline in development/reports/remediation-plan/ for review without replacing the approved live plan or specs. Include exact proposed canonical target paths and migration steps. Request approval before applying new baseline or coding. Explain which verified prerequisites can be reused without reimplementation.
```

## 14-apply-approved-change — Primjena odobrene izmjene baselinea

Kada: Nakon audita ili change requesta, tek nakon odobrenja prijedloga.
Parametri: [PROPOSAL_REF], [NEW_BASELINE_ID]

```text
I authorize applying the reviewed specification change proposal [PROPOSAL_REF] as new baseline [NEW_BASELINE_ID], not application implementation. Act as Software PM. Verify exact proposal content and my approval; stop if ambiguous. Preserve original source, previous approved baseline and historical states/reports; follow pipeline/UPGRADE-v2.md when migrating v1. Apply only approved canonical artifact changes and plan schema v2, preserve stable IDs and traceability. Run validation; report actual results, impacts and state migration strategy. Do not fabricate v2 completion for legacy features or overwrite runtime state. If state archival or reset is required, propose exact actions and obtain authorization before performing them. Do not start development, push or deploy. Present the new baseline for final execution approval.
```

## 15-change-request — Change request — nova funkcionalnost ili izmjena pravila

Kada: Za proširenje već odobrenog projekta.
Parametri: [CHANGE_DESCRIPTION]

```text
Act as Software PM. Change request: [CHANGE_DESCRIPTION]. Read current approved source, specs, architecture, plan, state and relevant implementation. Coordinate BA and affected specialists to assess impact on business rules, UX, APIs, schema, security, tests and dependencies. Keep existing IDs and distinguish new requirements from changes. Identify regression scope, backward compatibility, data migration and blocking decisions. Produce an implementation-ready change proposal with proposed feature specs, plan changes and baseline revision in development/reports/change-request/ (unique subfolder). Do not edit approved baseline or code before approval. Return impacted artifacts, alternatives, risks and explicit approval request.
```

## 16-bug-triage — Bug triage & regression plan

Kada: Kad korisnik prijavi konkretan bug.
Parametri: [BUG_DESCRIPTION]

```text
Act as Software PM. Reported defect: [BUG_DESCRIPTION]. Read relevant approved behavior and inspect existing implementation. Coordinate Tech Lead, QA and UX/UI Expert if user-facing. Reproduce in a safe test environment if possible; capture observed vs expected behavior, minimal reproduction, impact, affected feature/rule IDs and evidence. Distinguish root cause from hypotheses. Propose the smallest safe fix and a regression acceptance/test plan with appropriate UI checks. If expected behavior is unclear, ask the Product Owner rather than invent a rule. Save a defect/remediation proposal in development/reports/bug-triage/ with a unique ID. Do not change application code or approved specifications until the proposal is accepted and planned. Do not expose production data.
```

## 17-visual-review — VISUAL_REVIEW — ciljana provjera UI-ja

Kada: Za provjeru kandidata ili dijagnostiku konkretnog ekrana.
Parametri: [FEATURE_ID], [SCREEN_OR_ROUTE] (odaberi relevantno)

```text
Act as Software PM and delegate a fresh ux-ui-expert VISUAL_REVIEW for [FEATURE_ID] or screen [SCREEN_OR_ROUTE]. Read relevant approved UX specs, design system, acceptance IDs and actual code. Use safe fixtures; launch the app and exercise normal, invalid, loading, empty, success, failure/recovery and permission scenarios where relevant. Check responsive desktop/mobile layouts, keyboard/focus, contrast, component consistency and console. Capture and actually visually inspect screenshots; record observations and unverified checks. Do not change code, tests or approved specs.
If part of an active feature attempt, use its exact candidate SHA and attempt folder, follow pipeline/templates/review-contract.md, write ux-reviewer.json and verify candidate unchanged. Otherwise save a diagnostic report under development/reports/visual-diagnostics/ and do not claim a formal gate pass or mark done. Missing browser/vision or evidence is blocked for formal review.
```

## 18-review-candidate — Neovisni code review i QA kandidata

Kada: Za dodatnu provjeru aktivnog kandidata, ne zamjenjuje razvojnu petlju.
Parametri: [FEATURE_ID]

```text
Act as Software PM. Review active feature [FEATURE_ID] and its actual candidate. Read approved specs, pre-feature diff, check logs and pipeline/templates/review-contract.md. Obtain independent fresh code-reviewer and qa-reviewer invocations, and ux-ui-expert VISUAL_REVIEW if UI required. Reviewers must not edit source, tests, baseline or each other's reports. Bind reports to same actual candidate SHA and use the exact attempt directory; verify fingerprint after each review. Run the existing verify-reviews helper where applicable. If checks/logs or real independent invocation are missing, report blocked rather than invent evidence. Do not mark done solely from this diagnostic request; completion remains the coordinator/runner's responsibility under the full execution workflow. Do not implement fixes.
```

## 19-regression — Cross-feature regression & integration audit

Kada: Nakon više featurea ili prije izdanja.
Parametri: —

```text
Act as Software PM and coordinate QA, Code Reviewer and UX/UI Expert where applicable. Inspect the approved baseline and completed feature evidence, actual candidate and integration boundaries. Propose and execute authorized local/staging regression checks using synthetic data, including critical end-to-end flows, permissions, data integrity, migration compatibility, failure recovery and desktop/mobile UI where applicable. Identify cross-feature regressions, missing tests and drift from design system or architecture. Report exact commands, results, candidate revision and limitations in development/reports/regression/. Treat this as a separate audit, not a substitute for per-feature gates. Do not alter approved tests to pass, edit source, change completion state or deploy. Propose remediation if needed.
```

## 20-release-readiness — Release readiness / go-no-go

Kada: Prije produkcijskog izdanja.
Parametri: —

```text
Act as Software PM. Coordinate Tech Lead, QA, Code Reviewer, Architect and UX/UI Expert where applicable for a release-readiness assessment. Verify scope against approved baseline, required feature evidence, unresolved findings, actual candidate commit, regression results, security and migration risks, configuration, backup/recovery, deployment compatibility, smoke checks, monitoring and rollback or forward-recovery plan. Run only authorized safe checks; report what is not verified. Produce an evidence-based go/no-go recommendation and operational checklist in development/reports/release-readiness/. A recommendation is not authorization to release. Do not deploy, migrate production, push, merge, publish secrets or waive any required gate. Stop for release owner approval.
```

## 21-bounded-sdk-run — Ograničeni batch preko vanjskog SDK runnera

Kada: Tek kad je stvarna SDK integracija provjerena; nije Cloud AUTOPILOT.
Parametri: [MAX_FEATURES], [MAX_ATTEMPTS] (npr. 3 i 3)

```text
Act as Software PM in external/local SDK runner mode. I authorize at most [MAX_FEATURES] eligible features and at most [MAX_ATTEMPTS] total attempts per feature, within an explicitly configured environment, adapter timeout and model budget. Read README-OPENHANDS.md, actual runner help and current approved baseline. Confirm the real coder, independent code-reviewer, QA and UX reviewer adapters, browser/vision for UI, authorized branch, no concurrent runs, secure credentials and agreed cost/runtime controls. Do not use this prompt as permission to install software, disclose secrets or use untrusted commands. If any prerequisite is missing, stop and explain it.
Run validate and inspect existing runner state. Initialize only if this is a new approved baseline with no prior conflicting state; do not mix native and runner mode. Use documented run flags --coder, --code-reviewer, --reviewer and --ux-reviewer when required, --max-features and --max-attempts, plus an agreed --timeout. Use actual verified adapter argv, not invented commands. Stop at limit, blocker, cancellation or budget control; report actual results and persisted evidence. Do not push or deploy. This is not a request for an unattended Cloud automation or an unlimited loop.
```

## 22-cloud-automation-plan — AUTOPILOT — plan integracije (nije implementiran)

Kada: Kad želiš projektirati potpuno autonomni Cloud workflow.
Parametri: —

```text
Act as Software PM and Solution Architect. Assess the actual OpenHands account/platform capabilities and repository workflow for a future unattended AUTOPILOT integration. Inspect available official automation/delegation interfaces and current pipeline code; do not assume unavailable tools or invent APIs. Design a bounded controller with durable state, locks/idempotency, exact baseline and candidate binding, fresh independent reviewers, real test and visual evidence, interruption recovery, cancellation, budget and attempt limits, audit logs, secure credentials and approval boundaries. Define a small integration smoke test and failure scenarios. Report the distinction between Cloud-native automation and the existing external SDK runner. Produce a proposed architecture and feature plan; no automation creation, remote execution, credential changes or application changes until separately approved.
```
