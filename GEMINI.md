# GDSEMR-DEXA-2026: Project Guide

## Project Summary

**GDSEMR-DEXA-2026** is a medical DEXA (Dual-Energy X-ray Absorptiometry) bone density scan analysis and insurance validation system. It reads GE Lunar DPX DICOM secondary-capture reports (DICOM only; no OCR, no PDF), validates clinical data against Korean National Health Insurance Service (심평원 / HIRA) coverage guidelines and ISCD 2023 official positions, and generates clinical reports for EMR integration.

**Main Goal**: Prevent insurance claim denials by validating bone density results against WHO diagnostic criteria, HIRA Notice 2025-132 lumbar evaluation rules, and denosumab therapy schedule requirements.

## Architecture

### Module Structure
```
GDSEMR-DEXA-2026 (root)
├── gdsemr-core/           # Core business logic, rule engines, normalizers, data models
├── gdsemr-parser/         # DICOM reading (DicomFile) and Lunar DPX report parsing
├── gdsemr-storage/        # SQLite persistence layer and database manager
├── gdsemr-app/            # JavaFX GUI desktop application
└── gdsemr-web/            # Lightweight Javalin Web Server & SPA Client (Single Fat JAR)
```

### Key Classes

**gdsemr-core:**
- `ScoreBasisRules` — Selects evaluation basis (T-score vs. Z-score vs. REVIEW) per ISCD 2023 (SCORE-SEL-01) based on age, sex, and menopausal/ovariectomy status.
- `WhoRuleEngine` — WHO diagnostic classification (Normal, Osteopenia, Osteoporosis) based on T-score using exact decimal comparisons.
- `LumbarSpineRuleEngine` — Evaluates L1–L4 T-score mean per HIRA Notice 2025-132 (심평원 공고 제2025-132호); validates adjacent/cross-vertebra discrepancies (≥ 1.0) and requires documented reasons for exclusions; attaches device composite row as reference.
- `FemurRuleEngine` — Evaluates lowest score between Femoral Neck and Total Hip (excludes standalone Ward's and Trochanter per ISCD guidelines).
- `DxaInterpretationEngine` — Master orchestrator producing `OverallDxaDiagnosis` and structured clinical draft report.
- `TherapyScheduleRules` & `DenosumabRuleEngine` — Validates denosumab 180-day injection intervals, 28-day early injection tolerance (with documented reason), and 1-year (365-day) follow-up scan timing with 28-day early scan tolerance.
- `DxaNormalizer` — Format and range validation without guessing; flags low-confidence data for manual review.

**gdsemr-parser:**
- `DicomFile` — Minimal reader for uncompressed Implicit/Explicit VR Little Endian DICOM (with CP949 Korean text encoding fallback).
- `GlyphTableReader` — Pixel-exact glyph matching over `lunar-dpx-13.60.glyphs` (learned from dicom003). Undecodable cells return null.
- `LunarDpxDicomParser` — Header extraction from DICOM tags; table values parsed only for verified layouts (Lunar DPX, 13.60.033, All sites, 852×1100). Unreadable or inconsistent values are flagged `REQUIRES_REVIEW`, never rewritten.

**Table extraction plan (pixel glyph matching, not OCR):** Report tables are rendered with a fixed 8px bitmap font where identical digits share identical pixels. Each glyph is recognized by exact pixel reconstruction; if a cell cannot be reconstructed exactly, it remains null and is flagged `REQUIRES_REVIEW`. Applied only when Manufacturer Model Name is Lunar DPX and Software Version is 13.60.033 with a known layout (`ProtocolName`). Validated using format, range, T/Z sign cross-checks against YA%/AM%, and combination-BMD consistency checks.

**gdsemr-storage:**
- `SqliteDxaStorageService` — SQLite persistence (schema initialization, patient history, and DXA records CRUD).
- `DatabaseManager` — SQLite connection management (defaulting to `jdbc:sqlite:gdsemr_dexa.db`).

**gdsemr-app:**
- `DexaLauncher` — JavaFX application entry point.
- `DexaMainApp` — JavaFX application lifecycle and scene initialization.
- `DexaMainView` — Desktop UI layout, table binding, and manual review event handlers.
- `EmrIntegrationService` — EMR API integration stubs and export bridge.

**gdsemr-web:**
- `DexaWebServer` — Javalin 6 embedded server hosting REST APIs (`/api/dexa/*`) and serving static SPA assets from `classpath:/public`.
- `DexaWebService` — Web service orchestrator for DICOM upload parsing, real-time re-interpretation, and SQLite persistence.

## Development Workflow

### Build & Run
```bash
# Build all modules
./gradlew build

# Build single executable web Fat JAR (~22MB, standalone)
./gradlew :gdsemr-web:fatJar

# Run Web Server (accessible on port 8080 across clinic LAN)
./run-web.sh           # Linux / macOS
run-web.bat            # Windows

# Allow port 8080 through Windows Firewall (for other clinic PCs)
open-firewall.bat

# Run JavaFX GUI desktop app
./gradlew gdsemr-app:run

# Run module-specific tests
./gradlew gdsemr-core:test
./gradlew gdsemr-parser:test
./gradlew gdsemr-storage:test
./gradlew gdsemr-web:test
```

### Testing
- **Framework**: JUnit 5 + AssertJ
- **Core Rules**:
  - `HiraNotice2025132Test` (HIRA Notice 2025-132 L1-L4 mean rules)
  - `ScoreBasisRulesTest` & `ScoreBasisDisplayTest` (T-score vs. Z-score selection)
  - `WhoRuleEngineTest` & `BoundaryValueTest` (WHO classifications & decimal boundary precision)
  - `LumbarSpineRuleEngineTest` & `FemurRuleEngineTest` (segment exclusions & femur site selection)
  - `DenosumabRuleEngineTest` & `TherapyScheduleRulesTest` (180-day intervals, follow-up scan timing, 28-day early tolerance)
  - `DecidedRulesTest` & `EdgeCaseTest` (clinical edge cases and decision rules)
- **Parser**: `DicomExtractionTest`, `DicomSecondSampleTest`
- **Database**: `SqliteDxaStorageServiceTest`, `SqliteClinicalHistoryTest`
- **App & Web**: `EmrIntegrationServiceTest`, `DiagnosticReferenceTest`, `DexaWebServerTest`, `JavalinSetupTest`
- **Sample DICOM Data**: Set `GDSEMR_SAMPLE_DIR` environment variable pointing to local uncommitted sample DICOMs (`SampleFiles.java` skips tests gracefully when unset).

### Code Conventions
- **Encoding**: UTF-8 (all source files)
- **Java Version**: 25 (configured via Gradle toolchain in `build.gradle.kts`)
- **Compiler Args**: `-parameters` enabled for reflection metadata
- **Naming**:
  - Core models: Descriptive nouns (`BoneScore`, `DxaScanData`, `OverallDxaDiagnosis`, `PatientInfo`, `DxaExamInfo`, `LumbarSpineData`, `FemurData`)
  - Rule classes: `*Engine` or `*Rules` suffix (e.g., `WhoRuleEngine`, `ScoreBasisRules`, `LumbarSpineRuleEngine`)
  - Service classes: `*Service` suffix (e.g., `DexaWebService`, `SqliteDxaStorageService`)

## Important Medical Rules

> **Single Source of Truth (SSOT)**: All medical and reimbursement rules are formally defined in `docs/RULES.md`. Below is a summary with references to rule IDs.

### 1. Score Selection Basis (SCORE-SEL-01, ZSCORE-LOW-01)
- **Postmenopausal females** or **males aged ≥ 50**: Use **T-score** (WHO classification applies).
- **Premenopausal females** or **males aged < 50**: Use **Z-score**:
  - $Z \le -2.0$: *"Below the expected range for age"* (연령 기대치 이하)
  - $Z > -2.0$: *"Within the expected range for age"* (연령 기대 범위 이내)
  - WHO classification ("Osteoporosis") is **never** applied solely on BMD.
- **Females aged ≥ 40 without recorded menopause status**, or patients with unknown age/sex: Marked as `REVIEW` (판정 보류). Never default to normal.
- **Bilateral oophorectomy**: Treated as surgical menopause (T-score criteria applied).

### 2. Lumbar Spine Evaluation (LUMBAR-BASE-01 ~ LUMBAR-REVIEW-01)
- **Base Site (`LUMBAR-BASE-01`)**: L1–L4 AP Spine measurements.
- **Minimum Valid Segments (`LUMBAR-MIN-01`)**: At least 2 valid vertebrae required; if 3+ excluded, entire lumbar scan is unusable and femur criteria must be relied upon.
- **Discrepancy Check (`LUMBAR-ADJ-01`, `LUMBAR-EXCL-01`)**: Adjacent vertebra T-score difference ≥ 1.0 (BigDecimal precision) triggers exclusion candidacy; requires physician confirmation.
- **Mandatory Documentation (`LUMBAR-EXCL-02`)**: Exclusion requires both a standard reason code and detailed descriptive rationale.
- **HIRA Reimbursement Value (`LUMBAR-HIRA-2025`)**: Arithmetic mean T-score of all valid segments (non-consecutive segments allowed if ≥2).
- **ISCD Clinical Diagnosis (`LUMBAR-ISCD-01`)**: Prioritizes device composite row T-score for contiguous segments; non-consecutive segments fallback to mean with warning.
- **Review Segments (`LUMBAR-REVIEW-01`)**: Segments with missing T-score or `REQUIRES_REVIEW` confidence level are excluded from automatic evaluation.

### 3. Femur Measurement (ISCD 2023 / DIAG-SITE-01)
- **Criterion Site**: Lowest value between **Femoral Neck** and **Total Hip**.
- **Excluded Sites**: Standalone Ward's area and Greater Trochanter must never be used for diagnosis.

### 4. WHO Diagnostic Classification (for T-Score, WHO-THR-01)
- **Normal**: $T \ge -1.0$
- **Osteopenia**: $-2.5 < T < -1.0$
- **Osteoporosis**: $T \le -2.5$

### 5. Denosumab Therapy Rules (DMAB-INT-01, DMAB-EARLY-01, SCAN-EARLY-01)
- **Standard Injection Interval**: 6 months (180 days). Injections administered earlier than 180 days risk insurance claim denial.
- **Early Injection Tolerance (`DMAB-EARLY-01`)**: Administering within 28 days early (< 180 days but $\ge 152$ days) is permitted only if a documented clinical rationale is provided.
- **Follow-up Scan Interval (`SCAN-EARLY-01`)**: Minimum 1 year (365 days) from baseline/prior scan, and at least 6 months after the last injection. Early scan within 28 days is permitted only with documented justification.
- **Insurance Continuation**: Follow-up T-score determines reimbursement coverage continuation vs. patient self-pay.

## Data Model

### Core Entities
- **`PatientInfo`**: Patient ID, name, sex, date of birth / age, height (cm), weight (kg), ethnicity, menopause status.
- **`DxaExamInfo`**: Scan date/time, scanner model (e.g., "GE Healthcare Lunar DPX"), operator, protocol name.
- **`BoneScore`**: BMD (g/cm²), T-score, Z-score, BMC, area, parsing confidence level, and review notes.
- **`LumbarSpineData`**: Individual vertebra scores (L1, L2, L3, L4) and device composite combination rows.
- **`FemurData`**: Neck, Total Hip, DualFemur, Ward's, and Trochanter scores.
- **`DxaScanData`**: Aggregate scanned entity combining patient, exam, lumbar, and femur data.
- **`OverallDxaDiagnosis`**: Final diagnostic result, basis score, WHO classification, lowest T/Z site, insurance coverage advisory, and generated clinical text.

## Key Files & Paths
- **Project Root**: Repository root containing `build.gradle.kts` and `settings.gradle.kts`.
- **Module Configs**: `gdsemr-*/build.gradle.kts`
- **Database File**: `gdsemr_dexa.db` (created in current working directory).
- **Test Sample Data**: Configured via `GDSEMR_SAMPLE_DIR` environment variable (never commit identifiable patient DICOMs).
- **Documentation**:
  - `GEMINI.md`: Project developer guide and operational instructions (this file).
  - `docs/RULES.md`: Regulatory decision register, rule IDs, and clinical justifications.
  - `docs/DIAGNOSTIC_CRITERIA_KO.md` / `docs/DIAGNOSTIC_CRITERIA_EN.md`: Clinical diagnosis reference guide.
  - `docs/DIAGNOSTIC_REFERENCE.md`: Quick reference on HIRA and ISCD standards.
  - `docs/WEB_USER_GUIDE.md`: Web server deployment and clinic LAN setup guide.
  - `docs/archive/`: Legacy OCR-era research and bug reports.

## Web Server & Clinic Deployment

- **Stack**: Javalin 6 embedded on Jetty with Jackson JSON serialization.
- **Port**: Default `8080`, listening on `0.0.0.0` for clinic LAN access.
- **Single Fat JAR**: Built with `./gradlew :gdsemr-web:fatJar`, producing a standalone JAR (~22MB) requiring no external servlet container.
- **Key API Routes**:
  - `GET /api/dexa/health` — System status and standard version check.
  - `POST /api/dexa/parse` — Multipart DICOM upload, glyph extraction, and initial diagnosis.
  - `POST /api/dexa/interpret` — Dynamic re-interpretation with adjusted exclusions or clinical flags.
  - `POST /api/dexa/save-emr` — SQLite persistence and EMR record preparation.
  - `GET /api/dexa/history` — Patient historical scan retrieval for trend analysis.

---

**Last Updated**: 2026-12-06  
**Language**: Java 25 | **Build**: Gradle | **Web**: Javalin 6 | **UI**: JavaFX 21
