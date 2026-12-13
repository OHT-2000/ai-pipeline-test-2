# CODE_AUDIT — globalni code review

CODE_AUDIT
Act as Software PM and delegate to independent code-reviewer. Inspect the repository, approved specifications, architecture and engineering standards. Cover correctness, architecture, security, data integrity/concurrency, performance, maintainability, tests and regression. Identify duplicated business logic, unnecessary complexity, unbounded resources, insecure defaults, migration hazards, weak assertions, placeholders and incomplete behavior. Distinguish observed defects from hypotheses; include file/line where verified, evidence, impact, severity, recommended remediation and verification. Use safe local checks only when authorized; never attack external services or expose secrets.
Write a prioritized report and remediation proposal in development/reports/code-audit/. Identify cross-feature patterns and positive existing practices worth retaining. Do not rewrite code, modify approved specs or claim tests not run. Stop for approval.
