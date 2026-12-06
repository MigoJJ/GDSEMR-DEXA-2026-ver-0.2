# Project Plan

Last evaluated: 2026-12-06 (commit `7fd3f5b`). Rule-level decisions and sign-off status live in `docs/RULES.md`; this file tracks delivery.

## Current state

| Area | Status | Evidence |
|---|---|---|
| DICOM header reading | Done | `DicomFile`, `LunarDpxDicomParser` |
| Table reading (glyph matching) | Done for 1 layout: Lunar DPX 13.60.033, "All sites", 852×1100 | Verified on 2 local samples only |
| Rule engines (WHO, femur, lumbar HIRA 2025-132, score basis, denosumab, scan timing) | Done, provisional | 133 core tests pass; most rules unsigned in `RULES.md` |
| Storage (SQLite, clinical history) | Done | 5 storage tests |
| Web app (Javalin SPA, LAN) | Working | 6 web tests; user guide in `WEB_USER_GUIDE.md` |
| JavaFX app | Working, secondary to web | |
| EMR integration | Stub only | `EmrIntegrationService` |

Test run on 2026-12-06: 154 tests, 0 failures, **12 skipped**: all 9 parser tests (need `GDSEMR_SAMPLE_DIR`) and 3 `EmrIntegrationServiceTest` cases (`@Disabled` with a stale reason: "pixel-based reader is not implemented").

## Gaps found in this evaluation

1. **Parser has no coverage in a normal build.** Every parser test needs local patient samples, so CI and a plain `./gradlew test` never exercise `GlyphTableReader` or `LunarDpxDicomParser`.
2. **Web server serves patient data on the LAN without authentication.** `DexaWebServer` binds `0.0.0.0` with no login, no access log, and plain HTTP.
3. **Physician sign-off is missing** for SCORE-SEL-01, ZSCORE-LOW-01, DIAG-SITE-01, WHO-THR-01, LUMBAR-EXCL-01, DMAB-INT-01, DMAB-EARLY-01, SCAN-EARLY-01. The review log in `RULES.md` is empty. Until signed, outputs are drafts.
4. **Early-scan / early-injection reason is not captured in the UI.** The app always passes "no reason", so the 28-day tolerance in DMAB-EARLY-01 and SCAN-EARLY-01 can never apply.
5. **Open rule questions** (from `RULES.md`): age 18 vs 20 for Z-only; perimenopausal status (`MenopausalStatus` enum not yet created); calendar 6 months vs 180 days; secondary-cause hint list.
6. **Documentation drift:**
   - `CLAUDE.md` lumbar rule says "must use consecutive segments", but HIRA 2025-132 (implemented) averages any ≥2 valid segments.
   - `CLAUDE.md` says test DICOMs go in `DEXA_pdf_data/`; the actual mechanism is `GDSEMR_SAMPLE_DIR`.
   - Phase 4 still mentions a "multi-PDF test suite"; the project is DICOM only.
   - `GEMINI.md` duplicates `CLAUDE.md` and will diverge.
   - `RULES.md`: rows ZSCORE-LOW-01 and WHO-THR-01 have 5 cells instead of 6; unresolved item 8 ("Z site selection still T-based") contradicts update item 9 ("implemented").
   - `EmrIntegrationService.loadAndParsePdf` name is OCR-era.
7. **Uncommitted change:** clipboard fallback in `gdsemr-web/.../app.js` (looks ready to commit).

## Plan

### Milestone A: Safe for in-clinic pilot (next)

| # | Task | Done when |
|---|---|---|
| A1 | **Done 2026-12-06.** `SyntheticLunarReport` (parser `testFixtures`) draws a fictional report from the glyph library at test time; `SyntheticReportExtractionTest` (16 tests) checks all 75 cells, L1–L4 + 6 combinations, Neck/Wards/Troch/Shaft/Total, REQUIRES_REVIEW cases, and unverified layouts. Found and fixed infinite recursion in `DicomFile.charset()` when tag (0008,0005) is present | Parser tests run in a plain build |
| A2 | **Done 2026-12-06.** 3 EMR tests restored on the synthetic report; `loadAndParsePdf` → `loadAndParseDicom` | 0 `@Disabled` tests (171 tests, 9 skipped = local samples only) |
| A3 | Web access control: shared clinic PIN or per-user login, bind to configured interface, access log of who viewed/saved which exam | Unauthenticated request to `/api/dexa/*` returns 401 |
| A4 | Early-reason input in web + JavaFX UI (reason code + text), passed to `DenosumabRuleEngine` / `TherapyScheduleRules` | Within-28-day case with reason shows "allowed with reason" end to end |
| A5 | "Draft — not physician-signed" banner on every report while any applied rule is unsigned | Banner visible; disappears only when all applied rules are signed |
| A6 | Fix doc drift listed in gap 6 | `CLAUDE.md`, `RULES.md` agree with code |

### Milestone B: Physician review and rule closure

| # | Task | Done when |
|---|---|---|
| B1 | Physician review session over `RULES.md`; record decisions in the review log | Each rule signed or changed |
| B2 | Resolve 18 vs 20 age, calendar 6 months vs 180 days, perimenopause | Decisions recorded; tests named by rule ID |
| B3 | Introduce `MenopausalStatus` enum (PRE / PERI / POST / SURGICAL / UNKNOWN) replacing boolean flags | Storage migration + UI + `ScoreBasisRules` updated |
| B4 | Confirm ISCD 2023 PDF original for unquoted points (−1.0 boundary, paediatric cutoff) | Citations added in `RULES.md` |

### Milestone C: Parser coverage

| # | Task | Done when |
|---|---|---|
| C1 | Collect samples for the 2 pending protocols (spine-only, femur-only) and any other software version in use | Layout added, verified on ≥2 samples each |
| C2 | Regression corpus: run every local sample, compare to a hand-verified answer file kept outside the repo | Script reports 0 mismatches; mismatches only ever produce `REQUIRES_REVIEW` |
| C3 | Unsupported device/version/protocol shows a clear "manual entry" path in UI | No silent empty tables |

### Milestone D: EMR integration and reporting

| # | Task | Done when |
|---|---|---|
| D1 | Agree EMR target (copy-paste text, file drop, or API) with the clinic | Decision recorded |
| D2 | Report template finalised by physician (Korean wording, Z-score wording, HIRA references) | Template signed |
| D3 | Implement chosen EMR path, replace stub | Saved exam appears in EMR |
| D4 | Structured JSON export of each exam (versioned schema) | Schema file + round-trip test |

### Milestone E: Operations

- SQLite backup and restore procedure for the clinic server.
- Versioned release of the fat JAR with a changelog.
- Decide whether the JavaFX app is kept or retired in favour of the web app (two UIs double the work for A4/A5).
- Replace `GEMINI.md` with a pointer to `CLAUDE.md`, or generate one from the other.

## Order and rationale

A before B: the pilot is blocked by safety issues (no auth, no parser coverage, no draft banner), not by rule wording. B runs in parallel once a physician is available. C depends on obtaining new sample files. D waits on a clinic decision (D1).
