# Dependency-check data cache

The approved `backend-deps` check runs with `autoUpdate=false` so a check cannot
start an unbounded, unauthenticated NVD download:

```bash
mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7
```

That command requires a populated dependency-check data directory. A fresh
machine must provision it once before running the gate. Either copy the cache
from CI (the `~/.m2/repository/org/owasp/dependency-check-data/11.0` directory,
including `odc.mv.db`), or populate it with an NVD API key:

```bash
mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:update-only \
  -DautoUpdate=true -DnvdApiKey="$NVD_API_KEY"
```

Without an API key the initial download takes roughly 25 minutes. The gate
itself is offline and deterministic once the cache exists; `nvdValidForHours=24`
records the accepted cache age.
