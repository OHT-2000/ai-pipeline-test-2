# FEAT-008 check evidence

Attempt folder: `development/reports/FEAT-008/native-attempt-0001`

## frontend-lint

```
npm --prefix frontend run lint
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0001/logs/frontend-lint.log`

## backend-tests

```
mvn -B -f backend/pom.xml test -Dgroups=feature-008
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0001/logs/backend-tests.log`

## frontend-tests

```
npm --prefix frontend run test -- --run src/features/orders
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0001/logs/frontend-tests.log`

## backend-regression

```
mvn -B -f backend/pom.xml test -Dgroups=regression
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0001/logs/backend-regression.log`

## frontend-typecheck

```
npm --prefix frontend run typecheck
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0001/logs/frontend-typecheck.log`

## backend-deps

```
mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0001/logs/backend-deps.log`

## backend-static

```
mvn -B -f backend/pom.xml verify -DskipTests
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0001/logs/backend-static.log`

## frontend-deps

```
npm --prefix frontend run audit --audit-level=high
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0001/logs/frontend-deps.log`

## frontend-build

```
npm --prefix frontend run build
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0001/logs/frontend-build.log`

## frontend-browser

```
npm --prefix frontend run test:e2e
```
Exit code: 0
Log: `development/reports/FEAT-008/native-attempt-0001/logs/frontend-browser.log`
