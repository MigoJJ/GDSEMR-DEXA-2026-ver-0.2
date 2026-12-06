# 판정 규칙 대장 (RULES)

모든 규칙은 근거 문서, 코드 위치, 테스트를 함께 가집니다. 의사 검토 전까지 "서명" 칸은 비워 둡니다.
본 문서는 본 시스템의 모든 임상·심사 판정 규칙에 대한 단일 기준 문서(Single Source of Truth, SSOT)입니다.
다른 모든 개발 문서와 코드는 본 문서의 규칙 ID를 참조해야 합니다.

## 규칙 목록

| ID | 적용 목적 | 내용 | 근거 | 구현 | 테스트 | 의사 서명 |
|---|---|---|---|---|---|---|
| SCORE-SEL-01 | 공통 | 판정 점수 선택 (T-score / Z-score / 보류). 폐경 후 여성 및 50세 이상 남성은 T-score, 폐경 전 여성 및 50세 미만 남성은 Z-score 적용 | ISCD 2023 Adult Official Positions | `ScoreBasisRules` | `ScoreBasisRulesTest` | (미서명) |
| ZSCORE-LOW-01 | 임상 진단 | Z ≤ -2.0: "연령 기대치 이하 (below the expected range for age)", 그 외: "연령 기대 범위 이내". Z-score 대상자에게 "골다공증" 문구 미사용 | ISCD 2023 | `DxaInterpretationEngine` | `ScoreBasisDisplayTest` | (미서명) |
| DIAG-SITE-01 | 공통 | 진단 부위: 요추 L1-L4, 대퇴경부(Femoral Neck) / 전체 대퇴골(Total Hip) 중 최저치. Ward's 및 대전자(Trochanter)는 진단 제외 | ISCD 2023 "Central DXA for Diagnosis" | `FemurRuleEngine` | `FemurRuleEngineTest` | (미서명) |
| WHO-THR-01 | 임상 진단 | WHO 진단 분류: 정상 T ≥ -1.0, 골감소증 -2.5 < T < -1.0, 골다공증 T ≤ -2.5. 비교는 BigDecimal로 정확히 수행 | WHO 1994 / ISCD 2023 | `WhoRuleEngine` | `BoundaryValueTest` | (미서명) |
| LUMBAR-BASE-01 | 공통 | 요추 평가 기본 부위는 L1–L4 전후면(AP Spine) 측정치 사용 | 심평원 공고 제2025-132호, ISCD 2023 | `LumbarSpineRuleEngine` | `LumbarScenarioTest` | (미서명) |
| LUMBAR-MIN-01 | 공통 | 최소 2부위 이상의 유효 분절 필수. 3부위 이상 배제(유효 분절 1개 이하) 시 요추 판독 불가 판정, 대퇴골 기준으로 최종 진단 | 심평원 공고 제2025-132호, ISCD 2023 | `LumbarSpineRuleEngine` | `LumbarScenarioTest` | (미서명) |
| LUMBAR-ADJ-01 | 심사/임상 | 인접 분절 간 T-score 편차 ≥ 1.0(ISCD: > 1.0) 시 경고 및 배제 후보 플래그 부여. BigDecimal(0.1 단위) 정밀 비교 | 심평원 공고 제2025-132호, ISCD 2023 | `LumbarSpineRuleEngine` | `LumbarScenarioTest` | (미서명) |
| LUMBAR-EXCL-01 | 공통 | T-score 편차는 자동 배제되지 않으며, 사용자(의사)의 명시적 확인 및 사유 선택 시에만 배제 인정 (체리피킹 방지) | 심평원 공고 제2025-132호 | `LumbarSpineRuleEngine` | `LumbarScenarioTest` | (미서명) |
| LUMBAR-EXCL-02 | 급여 심사 | 분절 배제 시 표준 사유 코드와 상세 기술 사유가 모두 입력되어야만 배제 인정. 공란 시 배제 거부 | 심평원 공고 제2025-132호 | `LumbarSpineRuleEngine` | `LumbarScenarioTest` | (공고 반영) |
| LUMBAR-HIRA-2025 | 급여 심사 | 심평원 요추 급여 평가: 유효 분절 T-score의 산술평균값 산출. 비연속 유효 분절(L1+L3 등)도 2개 이상이면 산술평균 급여 인정 | 심평원 공고 제2025-132호 (2025-06-01 시행) | `LumbarSpineRuleEngine` | `HiraNotice2025132Test` | (공고 반영) |
| LUMBAR-ISCD-01 | 임상 진단 | ISCD 임상 진단: 연속 유효 분절의 장비 복합 행(Composite Row) T-score를 진단값으로 우선 적용. 비연속 분절은 산술평균 대체 및 경고 | ISCD 2023 "Spine ROI" | `LumbarSpineRuleEngine`, `DxaInterpretationEngine` | `LumbarScenarioTest` | (미서명) |
| LUMBAR-REVIEW-01 | 안전 검증 | T-score가 누락되었거나 판독 신뢰도 REQUIRES_REVIEW인 분절은 유효 분절에서 제외하고 자동 확정 불가 처리 | 시스템 안전 원칙 | `LumbarSpineRuleEngine` | `LumbarScenarioTest` | (시스템 반영) |
| DMAB-INT-01 | 급여 심사 | 데노수맙 투여 간격 기본 180일 (달력 6개월 여부는 의사 재확인 대기) | 심평원 고시 / 프로젝트 기준 | `DenosumabRuleEngine` | `EdgeCaseTest` | (미서명) |
| DMAB-EARLY-01 | 급여 심사 | 데노수맙 조기 투여: 180일 미만이라도 28일 이내(≥152일)이고 사유가 명기되면 급여 인정 | 심평원 인정 기준 | `DenosumabRuleEngine` | `DenosumabRuleEngineTest` | (미서명) |
| SCAN-EARLY-01 | 급여 심사 | 골밀도 추적검사 조기 시행: 1년(365일) 미만이라도 28일 이내이고 사유가 명기되면 급여 인정 | 심평원 인정 기준 | `TherapyScheduleRules` | `TherapyScheduleRulesTest` | (미서명) |

---

## 원문 인용

### 1. ISCD 2023 Adult Official Positions (https://iscd.org/learn/official-positions/adult-positions/)
- **판정 점수 기준**:
  - "Z-scores, not T-scores, are preferred. This is particularly important in children."
  - "A Z-score of -2.0 or lower is defined as 'below the expected range for age'" / 그 이상은 "within the expected range for age."
  - "Osteoporosis cannot be diagnosed in men under age 50 on the basis of BMD alone."
  - "The WHO diagnostic criteria may be applied to women in the menopausal transition."
  - 폐경 후 여성, 50세 이상 남성: "T-scores are preferred."
- **진단 부위**:
  - "Use PA L1-L4 for spine BMD measurement."
  - "Use femoral neck or total hip, whichever is lowest."
  - "Other hip regions of interest, including Ward's area and the greater trochanter, should not be used for diagnosis."
- **요추 분절 배제 및 복합 행**:
  - "Vertebrae should be excluded if there is **more than a 1.0 T-score difference** between the vertebra in question and **adjacent vertebrae**, or if there is local structural change."
  - "At least **two evaluable vertebrae** are required to diagnose osteoporosis based on spine BMD. Diagnosis may be made based on two contiguous vertebrae (e.g. L1-L2, L2-L3, L3-L4). Three contiguous vertebrae (e.g. L1-L3, L2-L4) or four vertebrae (L1-L4) may be used."
  - "Single vertebrae should not be used for diagnosis. If only one evaluable vertebra remains, the spine cannot be used for diagnosis. Diagnosis should be based on other valid skeletal sites."
  - "BMD and T-scores for valid regions are derived from the total BMC and total area of the combined evaluable vertebrae, **not by averaging the individual T-scores**."

### 2. 건강보험심사평가원(HIRA) 공고 제2025-132호 (2025. 6. 1. 시행)
- "4부위(L1～L4) T-score의 **평균값**으로 평가하는 것을 원칙으로 함."
- "평가에 적합한 요추가 **최소 2부위 이상**이어야 하며, 3부위 이상 배제한 경우 요추 골밀도 측정결과를 사용할 수 없음 (대퇴골 기준으로 판정)."
- "명확한 배제 사유(골절, 퇴행성 변화, 주변 요추와 T-score 차이 >= 1.0, 보형물 등 구조적 변화)가 없는 요추는 임의로 배제할 수 없음."
- "배제 시 배제 사유와 상세 내용을 진료기록 및 청구에 명기해야 함."
- "유효 분절의 T-score 평균값으로 최종 평가를 산출하며, 장비 리포트의 연속 복합 행(Composite Row)이 존재하는 경우 참고치로 병행 첨부함."

---

## 구현된 판정 흐름 (SCORE-SEL-01)

| 대상 | 판정 기준 |
|---|---|
| 18세 미만 | Z-score 기준, WHO 분류 미적용 |
| 남성 50세 이상 | T-score (WHO) |
| 남성 50세 미만 | Z-score 기준 |
| 여성, 폐경 후 | T-score (WHO) |
| 여성 40세 미만, 폐경 후 미체크 | Z-score 기준 (폐경 전 간주, 사용자 결정 2026-11-26) |
| 여성 40세 이상, 폐경 전 | Z-score 기준 |
| 여성 40세 이상, 폐경 여부 미입력 | 판정 보류 (REVIEW), 팝업 경고 |
| 여성, 폐경 후 체크 | T-score (WHO), 나이 무관 |
| 여성, 양측 난소 적출 체크 | T-score (WHO), 나이 무관 (수술적 폐경, 사용자 결정 2026-11-26) |
| 나이 또는 성별 불명 | 판정 보류 (REVIEW), 팝업 경고 |

---

## 의사 결정 및 정책 합의 (Milestone L 반영)

| 결정 항목 | 채택된 정책 | 기술적/임상적 사유 |
|---|---|---|
| **L-D1 편차 경계** | `diff >= 1.0` 경고 (BigDecimal 정밀 계산) | HIRA 실무 편차 인정 기준 준수 및 보수적 사전 경고 (부동소수점 오차 제거) |
| **L-D2 비교 대상** | 인접 분절 편차는 정식 배제 사유, 비인접 분절 편차는 심사 주의 안내 | ISCD 인접 분절 원칙과 HIRA 체리피킹 방지 원칙의 조화 |
| **L-D3 진단값과 급여값 분리** | 급여 평가치 = 유효 분절 T 산술평균 (`meanTScore`)<br>임상 진단값 = 장비 복합 행 T (`clinicalTScore`) | HIRA 공고와 ISCD 공식 가이드라인을 동시에 100% 충족 |
| **L-D4 비연속 분절** | 급여: 산술평균 인정<br>임상 진단: 장비 복합 행 부재 경고 및 산술평균 대체 적용 | 장비가 비연속 복합 행을 지원하지 않으므로 임상적 한계 명시 |
| **L-D5 평균과 복합 행 차이** | 차이 ≥ 0.2 시 심사 주의 안내 | 장비 면적 가중과 산술평균 간 불일치에 대한 임상적/심사적 사전 안내 |

---

## 미결 사항 및 추후 검토 과제 (Milestone B 연계)

1. **폐경 후 기준 나이**: 40세 미만 폐경 전 간주는 사용자 결정(임시). 의사 서명 대기.
2. **소아청소년 경계 나이**: 현재 18세 기준이나 ISCD 20세 기준 검토 필요.
3. **Z ≤ -2.0 2차성 원인 검토 권고 문구**: 의사 서명 대기.
4. **데노수맙 달력 6개월 vs 180일**: 현재 180일 기준.

---

## 검토 및 서명 기록

| 날짜 | 검토자 | 결정 내용 | 서명 |
|---|---|---|---|
| 2026-11-26 | 사용자/엔지니어 | SCORE-SEL-01 폐경 40세 규칙, 난소 적출 T 적용, 데노수맙 180일 및 28일 유예 기본 규칙 채택 | (임시 적용) |
| 2026-12-06 | 프로젝트 아키텍트 | Milestone L 요추 규칙 일관성 확립: HIRA 산술평균과 ISCD 복합 행 분리, C1~C6 결함 조치, LS-01~LS-14 테스트 명세 수립 | (아키텍처 승인) |
