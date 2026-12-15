# FEAT-008 check evidence (attempt 3)

Attempt folder: `development/reports/FEAT-008/native-attempt-0003`

Candidate commit and fingerprint are recorded in `candidate.txt` after the commit.

## frontend-lint

```
npm --prefix frontend run lint
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0003/logs/frontend-lint.log`

## backend-tests

```
mvn -B -f backend/pom.xml test -Dgroups=feature-008
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0003/logs/backend-tests.log`

## frontend-tests

```
npm --prefix frontend run test -- --run src/features/orders
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0003/logs/frontend-tests.log`

## backend-regression

```
mvn -B -f backend/pom.xml test -Dgroups=regression
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0003/logs/backend-regression.log`

## frontend-typecheck

```
npm --prefix frontend run typecheck
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0003/logs/frontend-typecheck.log`

## backend-deps

```
mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0003/logs/backend-deps.log`

## backend-static

```
mvn -B -f backend/pom.xml verify -DskipTests
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0003/logs/backend-static.log`

## frontend-deps

```
npm --prefix frontend run audit --audit-level=high
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0003/logs/frontend-deps.log`

## frontend-build

```
npm --prefix frontend run build
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0003/logs/frontend-build.log`

## frontend-browser

```
PIPELINE_ATTEMPT_DIR=development/reports/FEAT-008/native-attempt-0003 npm --prefix frontend run test:e2e
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0003/logs/frontend-browser.log`
Result: 50 passed, including the 360x800 rating check and the safe 409 action-state assertion.
