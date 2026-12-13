# OpenHands Software Development Pipeline v2.0

Ten skills (nine specialized roles plus shared protocol), eight named subagent definitions; PM is the top-level coordinator. New UX/UI & Frontend Expert (DESIGN, UX_AUDIT, VISUAL_REVIEW) and Code Reviewer (feature review, CODE_AUDIT). Independent code + QA gates for every feature; UX gate additionally for UI features. Default three total attempts, fail closed. Candidate SHA binds reviews to one code snapshot; missing reports or screenshots block pass. The runner validates evidence structure, not truth, reviewer independence, or visual quality. It is not a security sandbox.

## Existing project (recommended for v1.1 users)
Use the **upgrade overlay**, not the full starter; read `pipeline/UPGRADE-v2.md`. Merge AGENTS.md and custom skill edits. Preserve business specifications, plan, runtime state, reports and code; migrate explicitly to v2 schema with approved new baseline. Do not simply copy old state over. First run these in Cloud:

```text
UX_AUDIT
Read AGENTS.md and the ux-ui-expert skill. Launch the existing application using safe fixtures. Audit all screens and real error/recovery, loading, empty, success, accessibility and responsive states. Capture and visually inspect desktop/mobile screenshots. Write audit findings, propose a coherent design system and remediation features. Preserve existing backend and approved specifications. Stop for approval; do not implement.
```

```text
CODE_AUDIT
Delegate to the independent code-reviewer. Inspect the existing repository for correctness, security, architectural drift, duplication, maintainability, performance, data integrity and test quality. Produce prioritized evidence-backed findings and remediation proposals. Do not change code or approved specifications.
```

Then ask PM to consolidate findings into v2 plan and stop for approval. Design quality is not automatic: provide brand/style constraints or accept a proposed design direction.

## New project
Copy full starter including hidden `.agents/` into a new repository (template files are blocked scaffolding, not approved spec). Put business source in `specifications/source/`. In https://app.all-hands.dev/ connect repo/branch, restart conversation and verify custom subagents available in actual delegation tool. Request:

```text
SPECIFY
Act as Software PM. Read AGENTS.md and shared protocol. Delegate to BA, UX/UI Expert, Solution Architect, Database Expert when applicable, Tech Lead and QA for specification review. Generate canonical design artifacts and complete feature specs plus plan schema v2, including explicit UI impact and UX acceptance IDs. Validate and stop for Product Owner approval. Do not implement yet.
```

After approval, in either project:

```text
DEVELOP
Use pipeline/native-development.md. Implement the next eligible feature only. Run approved checks. Obtain separate Code Reviewer and QA reports and, for UI, UX/UI visual review with actual screenshots. Use same candidate SHA, validate report contracts and persist evidence. Stop after one feature or blocker.
```

Native mode is interactive one-feature checkpoint workflow; do not mix with runner state. Browser/vision capability is required for UI review. Use Playwright if available and authorized, and inspect actual screenshots with vision-capable tooling. If unavailable, block UI gate. Screenshot headers/presence are only structural checks. The default UI profile is web desktop/mobile; non-web UI requires adapting and approving the evidence profile, not skipping review.

## Optional external/local SDK runner (not a Cloud REST adapter)
Install mutually compatible OpenHands SDK/tools per https://docs.openhands.dev/sdk/getting-started in disposable trusted workspace. Set LLM_MODEL, LLM_API_KEY and optional LLM_BASE_URL via secure environment variables, never Git. Review plan argv commands. From root after approval:

```bash
python pipeline/runner/pipeline.py validate
python pipeline/runner/pipeline.py init
python pipeline/runner/pipeline.py run --coder '["python","pipeline/runner/openhands_sdk_adapter.py"]' --code-reviewer '["python","pipeline/runner/openhands_sdk_adapter.py"]' --reviewer '["python","pipeline/runner/openhands_sdk_adapter.py"]' --ux-reviewer '["python","pipeline/runner/openhands_sdk_adapter.py"]' --max-features 1 --max-attempts 3
python pipeline/runner/pipeline.py status
```

`init` only once per approved baseline; it will not overwrite existing state. `--reviewer` is QA; `--code-reviewer` always required, `--ux-reviewer` required if any unfinished ready UI exists. Increase feature limit only after testing real integration. `fingerprint` and `verify-reviews` helpers are also available for native mode. The adapter starts a fresh SDK conversation per role with terminal/file editor. It has no guaranteed browser or image-vision tool; configure appropriate tools/model or UI must remain blocked. Reviewers share workspace; instructions and fingerprint guard detect some writes but do not enforce sandbox isolation. Fingerprint includes tracked/nonignored untracked files, not Git-ignored files, report directories or runtime state; unsupported symlinks/submodules fail conservatively. Use Git and avoid ignored source. Review reports and screenshots must use safe synthetic data; don't commit sensitive logs. This is a trusted-command runner; do not execute unreviewed plan commands.

No deployed Cloud-native unattended automation, live SDK/LLM test, or verification against your actual account. Cloud availability of custom agents/browser tools varies. Local tests use synthetic adapters, not real UI screenshots or live code review. See TEST-RESULTS.txt in distribution.

## Reference docs
- https://docs.openhands.dev/sdk/guides/agent-file-based
- https://docs.openhands.dev/sdk/guides/task-tool-set
- https://docs.openhands.dev/overview/skills/keyword
- https://docs.openhands.dev/openhands/usage/automations/overview
- https://docs.openhands.dev/openhands/usage/use-cases/software-factory

## v2.1 prompt library (documentation-only update)
See [pipeline/prompts/README.md](pipeline/prompts/README.md) for 23 workflows, or [ALL-PROMPTS.md](pipeline/prompts/ALL-PROMPTS.md) for copy/paste. Existing v2.0 runtime, skills and schema are unchanged.
