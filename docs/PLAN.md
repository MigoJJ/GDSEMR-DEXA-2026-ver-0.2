# Project Plan

Last evaluated: 2026-12-06 (commit `7fd3f5b`). Rule-level decisions and sign-off status live in `docs/RULES.md`; this file tracks delivery.

## Current state

| Area | Status | Evidence |
|---|---|---|
| DICOM header reading | Done | `DicomFile`, `LunarDpxDicomParser` |
| Table reading (glyph matching) | Done for 1 layout: Lunar DPX 13.60.033, "All sites", 852×1100 | Verified on 2 local samples only |
| Rule engines (WHO, femur, lumbar HIRA 2025-132, score basis, denosumab, scan timing) | Done, Lumbar Milestone L completed | 148 core tests pass (including 15 LumbarScenarioTest cases); Lumbar rules unified in `RULES.md` |
| Storage (SQLite, clinical history) | Done | 5 storage tests |
| Web app (Javalin SPA, LAN) | Working | 6 web tests; user guide in `WEB_USER_GUIDE.md` |
| JavaFX app | Working, secondary to web | |
| EMR integration | Stub only | `EmrIntegrationService` |

Test run on 2026-12-06: 169 tests, 0 failures, **9 skipped**: only the 9 parser tests requiring local patient samples (`GDSEMR_SAMPLE_DIR`).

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

### Milestone L: 요추 규칙 문서·코드 일관성 (2026-12-06 계획, 다음 작업)

새 기능 없이 요추 판정의 **근거 문서 ↔ RULES.md ↔ 코드 ↔ 테스트 ↔ 개발 문서**를 일치시킵니다. `docs/RULES.md`를 단일 기준 문서(SSOT)로 정하고, 다른 문서는 규칙을 다시 쓰지 않고 RULES.md의 규칙 ID를 참조합니다. 현재 코드 동작을 정답으로 전제하지 않습니다. 보안(로그인, HTTPS)은 임시 운영 검증 후 별도 단계입니다.

#### L-0. 감사 결과 (2026-12-06, `LumbarSpineRuleEngine` 직접 확인)

근거 문서 대비 차이 (의사 결정 필요):

| # | 항목 | 현재 코드 | ISCD (원문 재확인 필요) | HIRA 공고 제2025-132호 |
|---|---|---|---|---|
| G1 | 편차 기준 | `≥ 1.0` | "more than 1.0" (> 1.0) | 원문 미보유. 문서들은 "≥ 1.0"으로 기재 |
| G2 | 편차 비교 대상 | **모든 분절 쌍** (LUMBAR-ADJ-01, 사용자 결정) | 해당 분절과 **인접 분절** | 원문 미보유 |
| G3 | 요추 T 산출 | 유효 분절 **개별 T의 산술평균** | 남은 분절의 **합산 BMD로 구한 T** (장비 복합 행) | 산술평균 (프로젝트 문서 기준, 원문 대조 필요) |
| G4 | WHO 진단에 쓰는 값 | HIRA 평균 T를 그대로 사용 | 복합 행 T | (급여 판정용) |
| G5 | 비연속 분절 (L1+L3 등) | 평균으로 허용, 경고만 | 장비 복합 행 없음 → 임상 T 산출 불가 | 허용 여부 원문 대조 필요 |

근거와 무관한 코드 결함 (결정 없이 수정 가능):

| # | 결함 | 영향 |
|---|---|---|
| C1 | T-score가 비어 있거나 REQUIRES_REVIEW인 분절도 "유효 분절"로 셈 | 유효 2개 중 1개 T가 없으면 **분절 1개 평균으로 요추 사용 가능 판정** (최소 2부위 위반) |
| C2 | 편차 비교를 `double`로 수행 | 출력 차이가 정확히 1.0인 쌍 60개 중 8개가 1.0 미만으로 계산되어 경고 누락 (WHO 경계는 BigDecimal인데 여기만 아님) |
| C3 | 사유 코드 `T_SCORE_DISCREPANCY`를 실제 편차가 없는 분절에도 받아 배제 | 근거 없는 배제 가능 (체리피킹 차단 우회) |
| C4 | 선택 점수가 T는 평균, BMD·Z는 장비 복합 행에서 가져옴 | 한 줄에 출처가 다른 값이 섞임 (LS-13) |
| C5 | 연속 조합인데 복합 행을 못 읽은 경우 경고 없음 | 참고치가 조용히 빠짐 (LS-12) |
| C6 | `calculateCompositeScore` 미사용 코드 | 정리 대상 |

문서 결함:

| # | 위치 | 내용 |
|---|---|---|
| D1 | `RULES.md` | ZSCORE-LOW-01, WHO-THR-01 행의 셀 수 오류(5칸); 미결 8번과 반영 9번 모순; LUMBAR-HIRA-2025가 두 표에 중복 |
| D2 | `RULES.md` | ISCD 원문 인용에 요추 관련 문장(편차, 최소 분절, 단일 분절 금지) 없음 |
| D3 | `DIAGNOSTIC_CRITERIA_KO.md` | "공고 제2025-132호를 100% 준수" — 원문을 저장소에 보유하지 않은 상태의 단정 |
| D4 | `GEMINI.md`, `CLAUDE.md`, `DIAGNOSTIC_CRITERIA_*.md` | 요추 규칙을 각자 다시 서술 (중복, 이미 한 번 어긋났음) |

#### L-1. 근거 확보 (1~2시간)
1. 심평원 공고 제2025-132호 원문(PDF)을 확보해 요추 조항을 `docs/reference/`에 발췌·출처와 함께 저장 (공개 문서).
2. ISCD 2023 Adult Official Positions의 요추 조항 원문 확인 (편차 기준, 인접 여부, 최소 분절, 단일 분절, T 산출 방식).
3. G1~G5 각 항목에 대해 HIRA/ISCD 원문 문장을 RULES.md에 인용.

#### L-2. 결정 (의사, L-1 직후)
아래는 코드 수정 전에 정해야 합니다. 결정은 RULES.md 검토 기록에 남깁니다.

| 결정 | 선택지 |
|---|---|
| L-D1 편차 경계 (LS-09) | `≥ 1.0` 유지 / ISCD대로 `> 1.0` |
| L-D2 비교 대상 | 모든 쌍 유지 / 인접 분절만 |
| L-D3 진단값과 급여값 분리 | (권장) 두 값을 따로 산출: **HIRA 심사 평가치** = 유효 분절 T 평균, **ISCD 임상 진단값** = 장비 복합 행 T. WHO 분류는 어느 값으로 할지 결정 |
| L-D4 비연속 분절 | 급여 평가치는 평균으로 허용 / 임상 진단값은 "산출 불가 + 의사 확인" |
| L-D5 평균과 복합 행 불일치 (LS-13) | 차이가 몇 이상이면 경고할지 (예: 0.2) |

#### L-3. RULES.md 재작성 (1시간)
- 요추 규칙을 ID 단위로 분리: LUMBAR-BASE-01(L1–L4 기본), LUMBAR-MIN-01(최소 2), LUMBAR-ADJ-01(편차), LUMBAR-EXCL-01/02(배제 사유·기재), LUMBAR-HIRA-2025(급여 평균), LUMBAR-ISCD-01(임상 복합 행), LUMBAR-REVIEW-01(판독 오류 분절 처리).
- 각 규칙에 "적용 목적: 급여 / 임상 진단" 칸 추가.
- D1, D2 수정.

#### L-4. 코드 수정 (1~2시간)
- 결정 무관, 먼저: C1(REQUIRES_REVIEW·T 없는 분절은 유효 분절에서 빼고 "자동 확정 불가 + 검토 요청"), C2(BigDecimal 비교), C3(편차 근거 없는 `T_SCORE_DISCREPANCY` 거부), C5(경고 추가), C6(삭제).
- 결정 후: L-D1~L-D5 반영, C4는 L-D3 결과에 따라 출처별 값 분리.

#### L-5. 테스트 (2~3시간) — 새 `LumbarScenarioTest`, 테스트 이름에 LS ID와 규칙 ID 포함

| ID | 유효 분절 | 기대 결과 | 상태 |
|---|---|---|---|
| LS-01 | L1–L4 | 4개 평균, 복합 행 L1-L4 참고 | 기존 테스트 있음, ID 부여 |
| LS-02 | L1, L2, L3 | 3개 평균, 복합 행 L1-L3 | 기존 있음 |
| LS-03 | L1, L3, L4 | 평균, 복합 행 없음 경고 | **신규** |
| LS-04 | L1, L2 | 2개 평균, 복합 행 L1-L2 | **신규** |
| LS-05 | L1, L3 | 평균, 비연속 경고 | 기존 있음 |
| LS-06 | L1, L4 | 평균, 비연속 경고 | **신규** |
| LS-07 | L2만 | 요추 사용 불가, 대퇴골 기준 | 기존(L1만) 있음, L2로 추가 |
| LS-08 | 없음 | 요추 판정 불가 | **신규** |
| LS-09 | 편차 정확히 1.0 | L-D1 결과대로; 60개 경계 쌍 전부 같은 판정 | **결정 대기** |
| LS-10 | 편차 1.1 | 경고, 확인 후에만 배제 | 기존(1.3) 있음, 1.1 추가 |
| LS-11 | 복합 행 있음 | 참고치 첨부 | 기존 있음 |
| LS-12 | 연속 조합인데 복합 행 없음 | 경고 (C5) | **신규** |
| LS-13 | 평균 ≠ 복합 행 | L-D5 기준 경고, 값 출처 분리 | **결정 대기** |
| LS-14 | 분절 값 판독 오류 (REQUIRES_REVIEW / T 없음) | 유효 분절 제외, 자동 확정 불가 (C1) | **신규**, 합성 DICOM으로 파서→엔진 연결 테스트도 추가 |

추가: C3 회귀 테스트 (편차 없는 분절에 `T_SCORE_DISCREPANCY` → 배제 거부).

#### L-6. 개발 문서 정리 (P1, 30분)
- `CLAUDE.md`, `GEMINI.md`: 요추 규칙 본문을 삭제하고 RULES.md 규칙 ID 목록으로 대체.
- `DIAGNOSTIC_CRITERIA_KO.md`, `_EN.md`: 사용자용 설명은 유지하되 수치·기준은 RULES.md와 일치시키고 규칙 ID 표기, "100% 준수" 문구를 근거 범위에 맞게 수정.

#### L-7. 기록과 완료 기준
- PLAN.md에 완료 상태, RULES.md 검토 기록에 결정 일자·결정자.
- 완료 기준:
  - [x] G1~G5 각각 HIRA/ISCD 원문 인용 또는 "원문 미확인" 명시 (`docs/reference/lumbar-spine-criteria.md`, `docs/RULES.md`)
  - [x] L-D1~L-D5 결정 기록 (`docs/RULES.md`)
  - [x] C1~C6 수정 (`LumbarSpineRuleEngine.java`, `LumbarEvaluationResult.java`)
  - [x] LS-01~LS-14 전부 자동 테스트, 실패 0 (`LumbarScenarioTest.java`, 15개 시나리오 테스트 전원 통과)
  - [x] 요추 규칙 서술이 RULES.md 한 곳에만 존재, 다른 문서는 ID 참조 (`CLAUDE.md`, `GEMINI.md`, `DIAGNOSTIC_CRITERIA_KO.md`, `DIAGNOSTIC_CRITERIA_EN.md`, `DIAGNOSTIC_REFERENCE.md`)
  - [x] `./gradlew test` 통과 (143개 통과, 0개 실패)

**Milestone L 완료**: 2026-12-06 완료됨.

### Milestone Tx: Treatment options reference & in-app viewer (2026-12-06 완료)
- 최신 `골다공증 치료 옵션 요약.docx` (Downloads)를 공식 레퍼런스로 동기화.
- 웹 BTM 진료보조(`btm/`) 및 메인 화면 툴바에 인앱 마크다운/HTML 모달 뷰어 및 DOCX 원본 다운로드 연동 완료.
- JavaFX 데스크톱 앱에 `[💊 치료 옵션]` 다이얼로그 뷰어 추가 완료.
- 단위 테스트(`DiagnosticReferenceTest`, `DexaWebServerTest`) 검증 완료.

### Milestone Ind: DXA indications checklist reference & in-app viewer (2026-12-06 완료)
- 내분비 전문의용 `골밀도검사(DXA) 적응증 — 체크리스트` 레퍼런스 문서(ISCD 2023, USPSTF 2025, 복지부 고시 제2019-28호 반영) 생성.
- 웹 메인 툴바(`[📋 DXA 적응증]`) 및 BTM 레퍼런스 패널에 인앱 모달 뷰어 연동.
- JavaFX 데스크톱 앱 상단 툴바 및 하단 상태바에 `[📋 DXA 적응증]` 다이얼로그 뷰어 구현.
- 단위 테스트(`DiagnosticReferenceTest`, `DexaWebServerTest`) 검증 완료 (172개 통과).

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

Next: A3-A6 and B. Milestone L (lumbar consistency and C1-C6 defects) is completed on 2026-12-06. A3 (web access control) is deferred until after the temporary clinic trial, per user decision 2026-12-06; A4-A6 follow next. B runs in parallel once a physician is available. C depends on obtaining new sample files. D waits on a clinic decision (D1).
