# FEAT-007 approved checks (coordinator-run)

Candidate: see candidate.txt. Commands were executed from the repository root with the exact argv from development/development-plan.json; logs are in logs/.

| Check | Command | Exit | Log |
|---|---|---|---|
| frontend-lint | `npm --prefix frontend run lint` | 0 | logs/frontend-lint.log |
| backend-tests | `mvn -B -f backend/pom.xml test -Dgroups=feature-007` | 0 | logs/backend-tests.log |
| frontend-tests | `npm --prefix frontend run test -- --run src/features/bidding` | 0 | logs/frontend-tests.log |
| backend-regression | `mvn -B -f backend/pom.xml test -Dgroups=regression` | 0 | logs/backend-regression.log |
| frontend-typecheck | `npm --prefix frontend run typecheck` | 0 | logs/frontend-typecheck.log |
| backend-deps | `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7` | 0 | logs/backend-deps.log |
| backend-static | `mvn -B -f backend/pom.xml verify -DskipTests` | 0 | logs/backend-static.log |
| frontend-deps | `npm --prefix frontend audit --audit-level=high` | 0 | logs/frontend-deps.log |
| frontend-build | `npm --prefix frontend run build` | 0 | logs/frontend-build.log |
| frontend-browser | `npm --prefix frontend run test:e2e` | 0 | logs/frontend-browser.log |

All ten approved checks exited 0. `backend-deps` and the dependency-check execution inside `backend-static` required a one-time NVD cache; it was populated with the documented `update-only` command before these runs.
