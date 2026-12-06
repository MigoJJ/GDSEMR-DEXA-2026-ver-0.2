# 판정 규칙 대장 (RULES)

> **단일 기준 문서 (SSOT)**: 모든 임상·심사 판정 규칙은 이 문서에 ID로 정의됩니다. 다른 문서와 코드는 이 ID를 참조합니다.
> 모든 규칙은 **근거 · 구현 위치 · 테스트 · 의사 서명**을 함께 가집니다. 의사 서명 전까지 모든 결과는 **임시 기준**입니다.

**표시 기호**

| 기호 | 의미 |
|---|---|
| ☐ | 의사 서명 대기 (미서명) |
| ☑ | 공고·고시 반영 또는 시스템 반영 (의사 서명은 별도) |
| ⚠ | 구현과 설계 문서가 다르거나, 파이프라인에 연결되지 않음 |

---

## 0. 한눈에 보기

| ☐/☑ | ID | 적용 목적 | 한 줄 요약 | 의사 서명 |
|---|---|---|---|---|
| ☐ | SCORE-SEL-01 | 공통 | 판정 점수 선택 (T / Z / 보류) | ☐ 미서명 |
| ☐ | ZSCORE-LOW-01 | 임상 진단 | Z ≤ -2.0 문구, "골다공증" 미사용 | ☐ 미서명 |
| ☐ | DIAG-SITE-01 | 공통 | 진단 부위 = 요추 + 대퇴 Neck/Total 중 최저 | ☐ 미서명 |
| ☐ | WHO-THR-01 | 임상 진단 | WHO 분류 (정상 / 골감소 / 골다공증) | ☐ 미서명 |
| ☐ | LUMBAR-BASE-01 | 공통 | 요추 기본 부위 L1–L4 AP | ☐ 미서명 |
| ☐ | LUMBAR-MIN-01 | 공통 | 유효 분절 2개 이상, 3개 이상 배제 시 요추 사용 불가 | ☐ 미서명 |
| ☐ | LUMBAR-ADJ-01 | 심사·임상 | 인접 분절 T 편차 ≥ 1.0 → 경고 | ☐ 미서명 |
| ☐ | LUMBAR-EXCL-01 | 공통 | 편차만으로 자동 배제 금지 (의사 확인 필요) | ☐ 미서명 |
| ☑ | LUMBAR-EXCL-02 | 급여 심사 | 배제는 사유 코드 + 상세 사유 모두 필요 | 공고 반영 |
| ☑ | LUMBAR-HIRA-2025 | 급여 심사 | 급여 평가치 = 유효 분절 T 산술평균 | 공고 반영 |
| ☐ | LUMBAR-ISCD-01 | 임상 진단 | 임상 진단 T = 장비 복합 행 T | ☐ 미서명 |
| ☑ | LUMBAR-REVIEW-01 | 안전 검증 | 검수 필요·T 누락 분절은 자동 평가 제외 | 시스템 반영 |
| ☐ | DMAB-INT-01 | 급여 심사 | 데노수맙 투여 간격 180일 | ☐ 미서명 |
| ☐ | DMAB-EARLY-01 | 급여 심사 | 28일 이내 조기 투여 + 사유 | ☐ 미서명 |
| ☐ | SCAN-EARLY-01 | 급여 심사 | 추적 DXA 조기 시행 + 사유 ⚠ | ☐ 미서명 |

---

## 1. 점수 기준 선택

### ☐ SCORE-SEL-01 · 판정 점수 선택 (T-score / Z-score / 보류)
- **내용**: 폐경 후 여성 및 50세 이상 남성은 T-score, 폐경 전 여성 및 50세 미만 남성은 Z-score를 적용합니다.
- **근거**: ISCD 2023 Adult Official Positions
- **구현**: `ScoreBasisRules` · **테스트**: `ScoreBasisRulesTest`
- **의사 서명**: ☐ 미서명

### ☐ ZSCORE-LOW-01 · Z-score 표기 문구
- **내용**: Z ≤ -2.0이면 "연령 기대치 이하 (below the expected range for age)", 그 외에는 "연령 기대 범위 이내". Z-score 대상자에게 "골다공증" 문구를 쓰지 않습니다.
- **근거**: ISCD 2023
- **구현**: `DxaInterpretationEngine` · **테스트**: `ScoreBasisDisplayTest`
- **의사 서명**: ☐ 미서명

---

## 2. 진단 부위와 WHO 분류

### ☐ DIAG-SITE-01 · 진단 부위
- **내용**: 요추 L1–L4와 대퇴 (Femoral Neck / Total Hip 중 최저값)을 사용합니다. Ward's 및 대전자(Trochanter)는 진단에서 제외합니다.
- **근거**: ISCD 2023 "Central DXA for Diagnosis"
- **구현**: `FemurRuleEngine` · **테스트**: `FemurRuleEngineTest`
- **의사 서명**: ☐ 미서명

### ☐ WHO-THR-01 · WHO 진단 분류
- **내용**: 정상 T ≥ -1.0 / 골감소증 -2.5 < T < -1.0 / 골다공증 T ≤ -2.5. 비교는 BigDecimal로 정확히 수행합니다.
- **근거**: WHO 1994 / ISCD 2023
- **구현**: `WhoRuleEngine` · **테스트**: `BoundaryValueTest`
- **입력 값**: 임상 진단 T (LUMBAR-ISCD-01 참조)
- **의사 서명**: ☐ 미서명

---

## 3. 요추 평가 (LUMBAR)

### ☐ LUMBAR-BASE-01 · 기본 부위
- **내용**: 요추 평가의 기본 부위는 L1–L4 전후면(AP Spine) 측정치입니다.
- **근거**: 심평원 공고 제2025-132호, ISCD 2023
- **구현**: `LumbarSpineRuleEngine` · **테스트**: `LumbarScenarioTest`
- **의사 서명**: ☐ 미서명

### ☐ LUMBAR-MIN-01 · 최소 유효 분절
- **내용**: 유효 분절은 최소 2개 이상이어야 합니다. 3개 이상 배제되면(유효 1개 이하) 요추 판독 불가로 보고 대퇴골 기준으로 최종 진단합니다.
- **근거**: 심평원 공고 제2025-132호, ISCD 2023
- **구현**: `LumbarSpineRuleEngine` · **테스트**: `LumbarScenarioTest`
- **의사 서명**: ☐ 미서명

### ☐ LUMBAR-ADJ-01 · 분절 간 T 편차 경고
- **내용**: 분절 간 T-score 편차 ≥ 1.0이면 경고하고 배제 후보로 표시합니다. 비교는 **원값**으로 BigDecimal 계산합니다 (0.1 단위 반올림 후 비교 금지).
- **근거**: 심평원 공고 제2025-132호, ISCD 2023 (ISCD 원문은 "more than 1.0"이며, 본 프로젝트는 L-D1에 따라 ≥ 1.0 적용)
- **구현**: `LumbarSpineRuleEngine` · **테스트**: `LumbarScenarioTest` (LS-09, LS-10, LS-15)
- **의사 서명**: ☐ 미서명

### ☐ LUMBAR-EXCL-01 · 자동 배제 금지
- **내용**: T-score 편차만으로는 자동 배제하지 않습니다. 사용자(의사)가 명시적으로 확인하고 사유를 선택한 경우에만 배제합니다 (체리피킹 방지).
- **근거**: 심평원 공고 제2025-132호
- **구현**: `LumbarSpineRuleEngine` · **테스트**: `LumbarScenarioTest`
- **의사 서명**: ☐ 미서명

### ☑ LUMBAR-EXCL-02 · 배제 사유 필수 기재
- **내용**: 분절 배제는 표준 사유 코드와 상세 기술 사유가 모두 있어야 인정합니다. 공란이면 배제를 거부합니다.
- **근거**: 심평원 공고 제2025-132호
- **구현**: `LumbarSpineRuleEngine` · **테스트**: `LumbarScenarioTest`
- **반영 상태**: 공고 반영 (의사 서명 별도)

### ☑ LUMBAR-HIRA-2025 · 심사용 산술평균 (급여 판정)
- **내용**: 심평원 급여 평가치는 유효 분절 T-score의 **산술평균**입니다. 비연속 유효 분절도 2개 이상이면 인정합니다.
- **구현 (2026-12-06 변경)**:
  - 평균 T: `LumbarEvaluationResult.meanTScore`, `meanScore`에 보관
  - 급여 판정: `OverallDxaDiagnosis.hiraReimbursementTScore` = min(요추 평균 T, 대퇴골 T) → `T ≤ -2.5`
- **근거**: 심평원 공고 제2025-132호 (2025-06-01 시행)
- **테스트**: `HiraNotice2025132Test`
- **반영 상태**: 공고 반영 (의사 서명 별도)

### ☐ LUMBAR-ISCD-01 · 임상 진단 T (복합 행)
- **내용**: 연속 유효 분절의 장비 복합 행 T-score를 임상 진단값으로 우선 사용합니다. 비연속 분절이거나 복합 행이 없으면 산술평균으로 대체하고 경고합니다.
- **구현 (2026-12-06 변경)**:
  - `selectedScore.T` = 복합 행 T (복합 행이 없으면 평균)
  - `clinicalTScore` = 동일 값
  - WHO 분류와 최저 T(`worstTScore`)에 사용
  - Z-score는 복합 행 Z 사용 (T와 같은 출처)
- **근거**: ISCD 2023 "Spine ROI"
- **구현 위치**: `LumbarSpineRuleEngine`, `DxaInterpretationEngine` · **테스트**: `LumbarScenarioTest`, `HiraNotice2025132Test`
- **의사 서명**: ☐ 미서명

### ☑ LUMBAR-REVIEW-01 · 검수 필요 분절 제외
- **내용**: T-score가 없거나 신뢰도가 REQUIRES_REVIEW인 분절은 유효 분절에서 제외하고 자동 확정하지 않습니다.
- **근거**: 시스템 안전 원칙
- **구현**: `LumbarSpineRuleEngine` · **테스트**: `LumbarScenarioTest`
- **반영 상태**: 시스템 반영

---

## 4. 데노수맙 및 추적검사 (급여 심사)

### ☐ DMAB-INT-01 · 투여 간격 180일
- **내용**: 데노수맙 기본 투여 간격은 180일입니다. 달력 6개월과의 차이는 의사 재확인 대기 중입니다.
- **근거**: 심평원 고시 / 프로젝트 기준
- **구현**: `DenosumabRuleEngine` · **테스트**: `EdgeCaseTest`
- **의사 서명**: ☐ 미서명

### ☐ DMAB-EARLY-01 · 조기 투여 (28일 이내)
- **내용**: 180일 미만이라도 28일 이내(≥ 152일)이고 사유가 명기되면 인정합니다.
- **근거**: 심평원 인정 기준
- **구현**: `DenosumabRuleEngine` · **테스트**: `DenosumabRuleEngineTest`
- **의사 서명**: ☐ 미서명

### ☐ SCAN-EARLY-01 · 추적 DXA 조기 시행 (28일 이내)
- **내용**: 1년(365일) 미만이라도 28일 이내이고 사유가 명기되면 인정합니다. 추가로 마지막 데노수맙 투여 후 180일 조건을 충족해야 합니다.
- **근거**: 심평원 인정 기준
- **구현**: `TherapyScheduleRules` · **테스트**: `TherapyScheduleRulesTest`
- **⚠ 주의**
  - 조기 사유는 **현재 검사** 기록에서 확인합니다 (2026-12-06 수정).
  - 이 클래스는 현재 판독 파이프라인에 연결되어 있지 않습니다. 파이프라인의 추적 판정은 `DenosumabRuleEngine`이 담당합니다. 두 클래스의 알림 문구와 판정이 다르므로 통합 여부를 정해야 합니다.
  - 일 수 상수는 `DenosumabRuleEngine` 값을 참조합니다.
- **의사 서명**: ☐ 미서명

---

## 5. 구현된 판정 흐름 (SCORE-SEL-01)

| 대상 | 판정 기준 | 비고 |
|---|---|---|
| 18세 미만 | Z-score | WHO 분류 미적용 |
| 남성 50세 이상 | T-score (WHO) | |
| 남성 50세 미만 | Z-score | |
| 여성, 폐경 후 | T-score (WHO) | |
| 여성, 양측 난소 적출 | T-score (WHO) | 나이 무관, 수술적 폐경 (사용자 결정 2026-11-26) |
| 여성 40세 미만, 폐경 미체크 | Z-score | 폐경 전 간주 (사용자 결정 2026-11-26) |
| 여성 40세 이상, 폐경 전 | Z-score | |
| 여성 40세 이상, 폐경 여부 미입력 | ⏸ 판정 보류 | 팝업 경고 |
| 나이 또는 성별 불명 | ⏸ 판정 보류 | 팝업 경고 |

---

## 6. 의사 결정 및 정책 합의 (Milestone L)

| 결정 | 채택된 정책 | 사유 |
|---|---|---|
| **L-D1** 편차 경계 | `diff ≥ 1.0` 경고 (BigDecimal, 원값 비교) | HIRA 실무 기준 준수, 보수적 사전 경고 |
| **L-D2** 비교 대상 | 인접 편차는 배제 사유, 비인접 편차는 심사 주의 안내 | ISCD 인접 원칙과 HIRA 체리피킹 방지의 조화 |
| **L-D3** 진단값과 급여값 분리 | 임상 진단 T = 복합 행 T (`selectedScore`, `clinicalTScore`)<br>급여 평가 T = 산술평균 (`meanTScore`, `hiraReimbursementTScore`) | HIRA 공고와 ISCD 가이드라인을 동시에 충족 |
| **L-D4** 비연속 분절 | 급여: 산술평균 인정<br>임상: 복합 행 부재 경고 후 산술평균 대체 | 장비가 비연속 복합 행을 지원하지 않음 |
| **L-D5** 평균과 복합 행 차이 | 차이 ≥ 0.2 시 심사 주의 안내 | 면적 가중과 산술평균의 불일치 사전 안내 |

> 임상 T와 급여 T가 WHO 경계 근처에서 다르면 분류와 급여 판정이 갈릴 수 있습니다. 상세 비교는 `docs/DIAGNOSTIC_REFERENCE.md`의 "요추 T-score 출처" 절을 참조합니다.

---

## 7. 원문 인용

### 7.1 ISCD 2023 Adult Official Positions
<https://iscd.org/learn/official-positions/adult-positions/>

- **점수 기준**
  - "Z-scores, not T-scores, are preferred. This is particularly important in children."
  - "A Z-score of -2.0 or lower is defined as 'below the expected range for age'" / 그 이상은 "within the expected range for age."
  - "Osteoporosis cannot be diagnosed in men under age 50 on the basis of BMD alone."
  - "The WHO diagnostic criteria may be applied to women in the menopausal transition."
  - 폐경 후 여성, 50세 이상 남성: "T-scores are preferred."
- **진단 부위**
  - "Use PA L1-L4 for spine BMD measurement."
  - "Use femoral neck or total hip, whichever is lowest."
  - "Other hip regions of interest, including Ward's area and the greater trochanter, should not be used for diagnosis."
- **요추 배제 및 복합 행**
  - "Vertebrae should be excluded if there is **more than a 1.0 T-score difference** between the vertebra in question and **adjacent vertebrae**, or if there is local structural change."
  - "At least **two evaluable vertebrae** are required to diagnose osteoporosis based on spine BMD. Diagnosis may be made based on two contiguous vertebrae (e.g. L1-L2, L2-L3, L3-L4). Three contiguous vertebrae (e.g. L1-L3, L2-L4) or four vertebrae (L1-L4) may be used."
  - "Single vertebrae should not be used for diagnosis. If only one evaluable vertebra remains, the spine cannot be used for diagnosis. Diagnosis should be based on other valid skeletal sites."
  - "BMD and T-scores for valid regions are derived from the total BMC and total area of the combined evaluable vertebrae, **not by averaging the individual T-scores**."

### 7.2 건강보험심사평가원(HIRA) 공고 제2025-132호 (2025. 6. 1. 시행)
- "4부위(L1～L4) T-score의 **평균값**으로 평가하는 것을 원칙으로 함."
- "평가에 적합한 요추가 **최소 2부위 이상**이어야 하며, 3부위 이상 배제한 경우 요추 골밀도 측정결과를 사용할 수 없음 (대퇴골 기준으로 판정)."
- "명확한 배제 사유(골절, 퇴행성 변화, 주변 요추와 T-score 차이 >= 1.0, 보형물 등 구조적 변화)가 없는 요추는 임의로 배제할 수 없음."
- "배제 시 배제 사유와 상세 내용을 진료기록 및 청구에 명기해야 함."
- "유효 분절의 T-score 평균값으로 최종 평가를 산출하며, 장비 리포트의 연속 복합 행(Composite Row)이 존재하는 경우 참고치로 병행 첨부함."

---

## 8. 미결 사항 (의사 확인 필요)

- [ ] **폐경 후 기준 나이**: 40세 미만 폐경 전 간주는 사용자 결정(임시). 의사 서명 대기.
- [ ] **소아청소년 경계 나이**: 현재 18세. ISCD 20세 기준 검토 필요.
- [ ] **Z ≤ -2.0 2차성 원인 검토 권고 문구**: 의사 서명 대기.
- [ ] **데노수맙 달력 6개월 vs 180일**: 현재 180일 기준.
- [ ] **급여 판정 기준 (평균 T vs 임상 T)**: 현재 급여는 HIRA 평균 T, WHO는 임상 T로 판정. 의사 확인 필요.
- [ ] **TherapyScheduleRules 통합 여부**: 파이프라인 미연결. 통합하거나 제거할지 결정 필요.

---

## 9. 검토 및 서명 기록

| 날짜 | 검토자 | 결정 내용 | 서명 |
|---|---|---|---|
| 2026-11-26 | 사용자/엔지니어 | SCORE-SEL-01 폐경 40세 규칙, 난소 적출 T 적용, 데노수맙 180일 및 28일 유예 기본 규칙 채택 | (임시 적용) |
| 2026-12-06 | 프로젝트 아키텍트 | Milestone L 요추 규칙 일관성 확립: HIRA 산술평균과 ISCD 복합 행 분리, C1~C6 결함 조치, LS-01~LS-14 테스트 명세 수립 | (아키텍처 승인) |
| 2026-12-06 | 개발 | 임상 T를 복합 행으로 전환, 급여 판정을 HIRA 평균 필드로 분리, 조기 검사 사유 확인 수정, 편차 원값 비교, LS-15 추가 | ☐ 미서명 |
