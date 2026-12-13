# OpenHands — Prompt katalog v2.1

Ovo je dodatak v2.0 pipelineu: 23 gotova prompta na engleskom, s hrvatskim uputama. Nema izmjena runnera, skillova ili schema formata. `SPECIFY`, `DEVELOP`, `UX_AUDIT` i `CODE_AUDIT` postojeći su načini rada; ostalo su prirodnojezični workflow promptovi, ne nove CLI/Cloud naredbe. `DESIGN` i `VISUAL_REVIEW` su modovi UX skilla.

## Kako koristiti

U OpenHands konverzaciji nad svojim repozitorijem kopiraj sadržaj odabranog `.md` prompta (bez naslovnog retka) ili zatraži da PM pročita točnu putanju, npr. `Read pipeline/prompts/01-specify.md and execute its instructions.` Ako prompt sadrži vrijednosti u uglatim zagradama, zamijeni ih stvarnim vrijednostima u chatu prije izvršavanja. Odobrenja šalji isključivo nakon pregleda konkretne verzije. Nemoj slati cijeli katalog kao jednu naredbu.

## Preporučeni slijed

- Novi projekt: 00 → 01 → po potrebi 02/03 → 04 → 05 → 06 (ponavljaj) → 19 → 20.
- Postojeći projekt s lošim frontend prikazom: 00 → 11 → 12 → 13 → odobri prijedlog → 14 → 04 → 05 → 06 → 19 → 20.
- Tijekom razvoja: 08 za status; 09 nakon prekida; 10 za blokadu; 15 za nove zahtjeve; 16 za bug; 17/18 za dodatne provjere.
- Više featurea: 21 isključivo uz provjerenu vanjsku SDK integraciju; 22 je plan buduće Cloud automatizacije, ne izvršiva naredba.

## Svi promptovi

| Prompt | Kada koristiti | Parametri |
|---|---|---|
| [00-preflight — Preflight — provjera okruženja](00-preflight.md) | Prije prve konverzacije, nakon nadogradnje ili promjene modela. | — |
| [01-specify — SPECIFY — novi projekt](01-specify.md) | Za novi projekt s poslovnom specifikacijom u specifications/source/. | — |
| [02-clarify-business — Razjašnjenje poslovnih pravila](02-clarify-business.md) | Kad BA ili PM prijavi otvorena poslovna pitanja. | — |
| [03-design — DESIGN — UX/UI baseline](03-design.md) | Nakon BA analize ili kao prijedlog dizajna postojećeg UI-ja. | — |
| [04-spec-quality — Specification readiness review](04-spec-quality.md) | Prije odobrenja razvojnog plana. | — |
| [05-approve-baseline — Odobrenje baselinea](05-approve-baseline.md) | Tek nakon stvarnog pregleda i prihvaćanja navedene verzije. | [BASELINE_ID] |
| [06-develop — DEVELOP — jedan feature](06-develop.md) | Nakon odobrenja; standardni OpenHands Cloud razvoj. | — |
| [07-develop-feature — DEVELOP — konkretan feature](07-develop-feature.md) | Kad želiš provjeriti ili odabrati određeni feature bez preskakanja redoslijeda. | [FEATURE_ID] |
| [08-progress — Status & next feature](08-progress.md) | Između iteracija; read-only pregled stanja. | — |
| [09-resume — DEVELOP — nastavak nakon prekida](09-resume.md) | Nakon prekida konverzacije ili sandboxa. | — |
| [10-recover-blocked — Oporavak blokiranog featurea](10-recover-blocked.md) | Nakon neuspjelih testova, iscrpljenih pokušaja ili nedostupnih alata. | [FEATURE_ID] |
| [11-ux-audit — UX_AUDIT — audit postojeće aplikacije](11-ux-audit.md) | Za loš dizajn, validacije, poruke grešaka i neujednačen UI. | — |
| [12-code-audit — CODE_AUDIT — globalni code review](12-code-audit.md) | Za tehnički dug, sigurnost, arhitekturu i regresije cijelog repozitorija. | — |
| [13-remediation-plan — PM konsolidacija audita](13-remediation-plan.md) | Nakon UX_AUDIT i/ili CODE_AUDIT; za postojeću aplikaciju. | — |
| [14-apply-approved-change — Primjena odobrene izmjene baselinea](14-apply-approved-change.md) | Nakon audita ili change requesta, tek nakon odobrenja prijedloga. | [PROPOSAL_REF], [NEW_BASELINE_ID] |
| [15-change-request — Change request — nova funkcionalnost ili izmjena pravila](15-change-request.md) | Za proširenje već odobrenog projekta. | [CHANGE_DESCRIPTION] |
| [16-bug-triage — Bug triage & regression plan](16-bug-triage.md) | Kad korisnik prijavi konkretan bug. | [BUG_DESCRIPTION] |
| [17-visual-review — VISUAL_REVIEW — ciljana provjera UI-ja](17-visual-review.md) | Za provjeru kandidata ili dijagnostiku konkretnog ekrana. | [FEATURE_ID], [SCREEN_OR_ROUTE] (odaberi relevantno) |
| [18-review-candidate — Neovisni code review i QA kandidata](18-review-candidate.md) | Za dodatnu provjeru aktivnog kandidata, ne zamjenjuje razvojnu petlju. | [FEATURE_ID] |
| [19-regression — Cross-feature regression & integration audit](19-regression.md) | Nakon više featurea ili prije izdanja. | — |
| [20-release-readiness — Release readiness / go-no-go](20-release-readiness.md) | Prije produkcijskog izdanja. | — |
| [21-bounded-sdk-run — Ograničeni batch preko vanjskog SDK runnera](21-bounded-sdk-run.md) | Tek kad je stvarna SDK integracija provjerena; nije Cloud AUTOPILOT. | [MAX_FEATURES], [MAX_ATTEMPTS] (npr. 3 i 3) |
| [22-cloud-automation-plan — AUTOPILOT — plan integracije (nije implementiran)](22-cloud-automation-plan.md) | Kad želiš projektirati potpuno autonomni Cloud workflow. | — |

## Sigurnosne granice i stanje

Koristi odobreni baseline, sigurne testne podatke, odgovarajući Git branch i stvarne neovisne reviewere. UI review bez browsera, vision mogućnosti ili potrebnih dokaza ostaje blokiran. Ne mijenjaj odobrene specifikacije radi prolaska testova. Native i runner stanje ne miješaju se. Niti jedan prompt sam po sebi ne omogućuje autonomnu Cloud petlju, ne instalira integracije i ne zaobilazi odobrenja. Prije produkcije potrebna je posebna autorizacija.
