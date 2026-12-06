# GDSEMR-DEXA-2026: Project Guide

## Project Summary

**GDSEMR-DEXA-2026** is a medical DEXA (Dual-Energy X-ray Absorptiometry) bone density scan analysis and insurance validation system. It reads GE Lunar DPX DICOM secondary-capture reports (DICOM only; no OCR, no PDF), validates data against Korean insurance (심평원) coverage guidelines, and generates clinical reports for EMR integration.

**Main Goal**: Prevent insurance claim denials by validating bone density results comply with WHO diagnostic criteria and denosumab therapy schedules.

## Architecture

### Module Structure
```
GDSEMR-DEXA-2026 (root)
├── gdsemr-core/           # Core business logic, rule engines, normalizers
├── gdsemr-parser/         # DICOM reading (DicomFile) and Lunar DPX report parsing
├── gdsemr-storage/        # SQLite persistence layer
├── gdsemr-app/            # JavaFX GUI desktop application
└── gdsemr-web/            # Lightweight Javalin Web Server & SPA Client (Single Fat JAR)
```

### Key Classes

**gdsemr-core:**
- `DxaNormalizer` — Format and range checks (strict validation without guessing; flags review)
- `WhoRuleEngine` — WHO diagnostic classification (Normal/Osteopenia/Osteoporosis by T-score)
- `LumbarSpineRuleEngine` — Evaluates L1-L4 T-score mean per HIRA Notice 2025-132; attaches device composite row as reference
- `FemurRuleEngine` — Lowest between Neck and Total hip (excludes standalone Wards/Troch)
- `DxaInterpretationEngine` — Master orchestrator producing OverallDxaDiagnosis and clinical draft report
- `TherapyScheduleRules` & `DenosumabRuleEngine` — Validates denosumab 180-day injection intervals, 28-day early tolerance, and 1-year follow-up scan timing

**gdsemr-parser:**
- `DicomFile` — Minimal reader for uncompressed Implicit/Explicit VR Little Endian DICOM (CP949 text fallback)
- `GlyphTableReader` — Pixel-exact glyph matching over `lunar-dpx-13.60.glyphs` (learned from dicom003). Undecodable cells return null
- `LunarDpxDicomParser` — Header from DICOM tags; table values read only for the verified layout (Lunar DPX, 13.60.033, All sites, 852×1100). Unreadable or inconsistent values are flagged REQUIRES_REVIEW, never rewritten

**Table extraction plan (pixel glyph matching, not OCR):** The report tables are rendered with a fixed 8px bitmap font, so identical digits share identical pixels. Recognize each glyph by exact pixel reconstruction; if a cell cannot be reconstructed exactly, leave it unknown and flag REQUIRES_REVIEW. Apply only when Manufacturer Model Name = Lunar DPX and Software Versions = 13.60.033 with a known layout (ProtocolName). Validate with format, range, T/Z sign vs YA%/AM% (cross-check only, never to rewrite values), and combination-BMD consistency checks.

**gdsemr-storage:**
- `SqliteDxaStorageService` — SQLite persistence (init scripts, CRUD operations)
- `DatabaseManager` — Connection pooling and schema management

**gdsemr-app:**
- `DexaLauncher` — JavaFX application entry point
- `DexaMainApp` — Application lifecycle and initialization
- `DexaMainView` — Main UI layout and event handlers
- `EmrIntegrationService` — EMR API integration stubs

**gdsemr-web:**
- `DexaWebServer` — Javalin 6 embedded Jetty web server hosting REST APIs and serving SPA
- `DexaWebService` — Web service orchestrator for parsing, real-time re-interpretation, and storage

## Development Workflow

### Build & Run
```bash
# Build all modules
./gradlew build

# Build single executable web Fat JAR (22MB, standalone)
./gradlew :gdsemr-web:fatJar

# Run Web Server (accessible from any browser in the clinic)
./run-web.sh           # Linux / macOS
run-web.bat            # Windows

# Run GUI desktop app
./gradlew gdsemr-app:run

# Run specific tests
./gradlew gdsemr-parser:test
./gradlew gdsemr-storage:test
```

### Testing
- **Framework**: JUnit 5 + AssertJ
- **Target**: `DicomExtractionTest`, `DicomSecondSampleTest` (parser module)
- **Database**: `SqliteDxaStorageServiceTest` (storage module)
- **Service**: `EmrIntegrationServiceTest` (app module)
- **Logs**: `testLogging` configured to show passed/skipped/failed events

### Code Conventions
- **Encoding**: UTF-8 (all source files)
- **Java Version**: 25 (see `build.gradle.kts` toolchain)
- **Compiler Args**: `-parameters` enabled for reflection metadata
- **Naming**: 
  - Core models: `Dxa*` prefix (e.g., `DxaMeasurement`, `DxaResult`)
  - Rule classes: `*Engine` or `*Adjudicator` suffix
  - Service classes: `*Service` suffix
  - Storage classes: `*Service` suffix (e.g., `SqliteDxaStorageService`)

## Important Medical Rules

> **Single Source of Truth (SSOT)**: All medical and reimbursement rules are formally defined in `docs/RULES.md`. Below is a summary with references to rule IDs.

### 1. Score Selection Basis (SCORE-SEL-01, ZSCORE-LOW-01)
- Postmenopausal females or males aged ≥ 50: Use T-score (WHO classification).
- Premenopausal females or males aged < 50: Use Z-score (`Z <= -2.0`: "below the expected range for age", no "Osteoporosis" label).
- Age ≥ 40 females with unknown menopause status: Marked as `REVIEW` (pending).

### 2. Lumbar Spine Evaluation (LUMBAR-BASE-01 ~ LUMBAR-REVIEW-01)
- **Base Site (`LUMBAR-BASE-01`)**: L1–L4 AP Spine measurements.
- **Minimum Valid Segments (`LUMBAR-MIN-01`)**: At least 2 valid vertebrae required; if 3+ excluded, entire lumbar scan is unusable and femur criteria must be used.
- **Discrepancy Check (`LUMBAR-ADJ-01`, `LUMBAR-EXCL-01`)**: Adjacent vertebra T-score difference ≥ 1.0 (BigDecimal precision) triggers exclusion candidacy; requires physician confirmation.
- **Mandatory Documentation (`LUMBAR-EXCL-02`)**: Exclusion requires both a standard reason code and detailed descriptive rationale.
- **HIRA Reimbursement Value (`LUMBAR-HIRA-2025`)**: Arithmetic mean T-score of all valid segments (non-consecutive segments allowed if ≥2).
- **ISCD Clinical Diagnosis (`LUMBAR-ISCD-01`)**: Prioritizes device composite row T-score for contiguous segments; non-consecutive segments fallback to mean with warning.
- **Review Segments (`LUMBAR-REVIEW-01`)**: Segments with missing T-score or `REQUIRES_REVIEW` confidence level are excluded from automatic evaluation.

### 3. Femur Measurement (DIAG-SITE-01)
- **Criterion site**: Lowest between Femoral Neck and Total Hip (Ward's and Trochanter are excluded).

### 4. WHO Classification (WHO-THR-01)
- **Normal**: T-score ≥ -1.0
- **Osteopenia**: -2.5 < T-score < -1.0
- **Osteoporosis**: T-score ≤ -2.5

### 5. Denosumab Therapy Rules (DMAB-INT-01, DMAB-EARLY-01, SCAN-EARLY-01)
- **Standard Injection Interval**: 180 days (6 months).
- **Early Injection Tolerance (`DMAB-EARLY-01`)**: Allowed within 28 days early (< 180 days, ≥ 152 days) only with documented clinical rationale.
- **Follow-up Scan Interval (`SCAN-EARLY-01`)**: Minimum 1 year (365 days) from prior scan and ≥ 180 days from last injection; 28-day early tolerance with documented reason.

## Data Model

### Core Fields
- **Patient**: name, sex, age/DOB, height (cm), weight (kg), ethnicity
- **Exam**: date/time, device (e.g., "GE Healthcare Lunar DPX"), reference group, facility
- **Measurements**: BMD (g/cm²), T-score, Z-score for each spinal level and femur site
- **Flags**: Low-confidence parsing, out-of-range values, missing required fields

## Key Files & Paths
- **Project root**: repository root (the directory containing `build.gradle.kts`)
- **Main build file**: `build.gradle.kts`
- **Module configs**: `gdsemr-*/build.gradle.kts`
- **Database file**: `gdsemr-app/gdsemr_dexa.db`
- **Test data**: set `GDSEMR_SAMPLE_DIR` to a folder with local DICOM samples (untracked; contains identifiable patient data, never commit). Tests tagged `local-samples` are skipped when it is unset
- **Documentation**: `CLAUDE.md` (this file), `docs/PLAN.md` (delivery plan), `docs/RULES.md` (rule register), `docs/archive/` (OCR-era records)

## Development Phases

Full plan, gap list and milestones: `docs/PLAN.md` (evaluated 2026-12-06). Summary:

- **Done**: DICOM header + glyph table reader (1 layout), rule engines (provisional), SQLite storage, web SPA, JavaFX app
- **Milestone A (next, pilot safety)**: synthetic parser fixture so parser tests run without patient data; web authentication; early-reason input in UI; "not physician-signed" banner; doc fixes
- **Milestone B**: physician sign-off of `docs/RULES.md`; `MenopausalStatus` enum; open questions (age 18/20, 180 days vs 6 months)
- **Milestone C**: remaining protocols (spine-only, femur-only), regression corpus
- **Milestone D**: EMR integration (replace stub), signed report template, JSON export
- **Milestone E**: backup, releases, JavaFX keep/retire decision

## Special Considerations

### JavaFX GUI
- JavaFX dependencies and platform-specific modules are configured by the OpenJFX Gradle plugin.
- Main class: `com.gdsemr.dexa.app.DexaLauncher`

### Dependencies
- **Data**: Jackson 2.18.2 + JSR310 (JSON & LocalDateTime)
- **Logging**: SLF4J 2.0.16 (slf4j-simple in tests)
- **Database**: SQLite JDBC 3.46.1

### Error Handling & Confidence
- Parser assigns low-confidence flags to ambiguous fields
- UI highlights flagged values for manual review before submission
- Validation errors (medical rule violations) trigger alarm logs and UI warnings

## Tips for Future Work

1. **Adding new DEXA devices**: Create a `*DicomParser` class implementing `DxaParsingContract`
2. **New insurance rules**: Add method to `DxaInterpretationEngine` or create/update `*RuleEngine` class
3. **Database schema**: Update via `DatabaseManager` and add migration in test fixtures
4. **UI feedback**: Hook into `DexaMainView` event handlers; use `EmrIntegrationService` stub for API stubs
5. **Testing DICOM**: Point `GDSEMR_SAMPLE_DIR` at local samples (never commit them); tests tagged `local-samples`

---

**Last Updated**: 2026-12-06  
**Language**: Java 25 | **Build**: Gradle | **UI**: JavaFX 21
