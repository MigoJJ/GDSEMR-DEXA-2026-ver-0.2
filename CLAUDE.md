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

### Lumbar Spine (L1–L4) Validation
1. **Minimum 2 valid segments** required; if 3+ excluded, entire lumbar result cannot be used
2. **No arbitrary selection**: Cannot pick only low T-scores. Per HIRA Notice 2025-132 the result is the mean T-score of all valid segments (≥2, non-consecutive allowed); the device's consecutive-segment composite row is attached as reference
3. **Exclusion allowed when**:
   - Adjacent segment T-score difference ≥ 1.0
   - Clinical reason documented (degenerative change, fracture, hardware/artifact)
4. **Device composite rows** (reference only): L1-L4, L1-L3, L2-L4, L3-L4 depending on exclusions

### Femur Measurement
- **Criterion site**: Total or Neck (whichever is lower) — Ward's and Trochanter alone are not acceptable

### Final Diagnosis (WHO)
- **Normal**: T-score ≥ -1.0
- **Osteopenia**: -2.5 < T-score < -1.0
- **Osteoporosis**: T-score ≤ -2.5

### Denosumab Therapy Rules
- **Injection interval**: 6-month (180-day) spacing; early injection = claim denial
- **Follow-up scan**: Min 1 year (365 days) after initial treatment, min 6 months after last injection
- **Insurance decision**: Based on T-score at follow-up, determines coverage continuation or full patient cost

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
