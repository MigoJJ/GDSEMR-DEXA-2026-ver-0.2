package com.gdsemr.dexa.core.rules;

import com.gdsemr.dexa.core.model.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/**
 * HIRA (건강보험심사평가원 공고 제2025-132호) 및 ISCD 2023 가이드라인에 따른
 * 요추(AP Spine L1-L4) 평가 및 삭감 방지 규칙 엔진.
 *
 * 규칙 정의 (docs/RULES.md 단일 진실의 원천):
 * 1. LUMBAR-BASE-01: L1~L4 전후면 측정치를 기본 평가 대상으로 함.
 * 2. LUMBAR-MIN-01: 평가에 적합한 요추가 최소 2부위 이상이어야 하며, 3부위 이상 배제(유효 분절 1개 이하) 시
 *    요추 골밀도 측정결과는 인정되지 않으며 대퇴골 기준으로 최종 진단해야 함.
 * 3. LUMBAR-REVIEW-01: T-score가 없거나 REQUIRES_REVIEW 플래그가 있는 분절은 자동 평가에서 제외(수동 검수 필요).
 * 4. LUMBAR-ADJ-01: 인접 분절 간 T-score 편차 >= 1.0 (BigDecimal 비교) 시 배제 후보로 지정.
 * 5. LUMBAR-EXCL-01 & 02: T-score 편차는 자동 배제되지 않으며, 사용자 확인 및 필수 사유(코드+상세)가 있어야 배제 인정.
 * 6. LUMBAR-HIRA-2025: 심평원 급여 평가는 유효 분절 T-score의 산술평균값(meanT)을 적용 (비연속 분절도 2부위 이상이면 인정).
 * 7. LUMBAR-ISCD-01: ISCD 임상 진단은 연속 분절의 장비 복합 행(Composite Row) T-score를 우선 적용하며,
 *    비연속 분절인 경우 장비 복합 행 부재 경고와 함께 산술평균을 대체 적용.
 */
public class LumbarSpineRuleEngine {

    public LumbarEvaluationResult evaluate(LumbarSpineData spineData, List<LumbarClinicalFlag> clinicalFlags) {
        LumbarEvaluationResult result = new LumbarEvaluationResult();
        if (spineData == null) {
            result.setSpineUsable(false);
            result.addWarning("요추(AP Spine) 측정 데이터가 존재하지 않습니다.");
            result.setAuditRationale("요추 측정 데이터 부재로 판정 불가.");
            return result;
        }

        // Map clinical flags
        Map<SpineVertebra, LumbarClinicalFlag> flagsMap = new EnumMap<>(SpineVertebra.class);
        if (clinicalFlags != null) {
            for (LumbarClinicalFlag flag : clinicalFlags) {
                if (flag.getVertebra() != null) {
                    flagsMap.put(flag.getVertebra(), flag);
                }
            }
        }

        // 1. Check presence and validity of individual vertebrae (LUMBAR-BASE-01, LUMBAR-REVIEW-01)
        List<SpineVertebra> measured = new ArrayList<>();
        List<SpineVertebra> evaluable = new ArrayList<>();

        for (SpineVertebra v : SpineVertebra.allLevels()) {
            BoneScore score = spineData.getVertebraScore(v);
            if (score != null) {
                measured.add(v);

                // C1 & LUMBAR-REVIEW-01: Check review confidence level and presence of T-score
                if (score.getConfidenceLevel() == ConfidenceLevel.REQUIRES_REVIEW) {
                    result.setHasUnreviewedVertebrae(true);
                    String notes = score.getParsingNotes() != null && !score.getParsingNotes().isEmpty()
                            ? String.join("; ", score.getParsingNotes()) : "수동 검수 필요";
                    result.addWarning(String.format("[수동 검수 필요] %s 부위 수치에 신뢰도 검수 플래그가 있습니다: %s (유효 분절에서 제외)",
                            v.getLabel(), notes));
                } else if (score.getTScore() == null) {
                    result.setHasUnreviewedVertebrae(true);
                    result.addWarning(String.format("[수동 검수 필요] %s 부위 T-score 수치가 누락되어 평가 대상에서 제외됩니다.", v.getLabel()));
                } else {
                    evaluable.add(v);
                }
            }
        }

        if (measured.isEmpty()) {
            result.setSpineUsable(false);
            result.addWarning("L1-L4 개별 요추 측정치가 없습니다.");
            result.setAuditRationale("L1-L4 개별 요추 측정치 부재로 판정 불가.");
            return result;
        }

        if (evaluable.isEmpty()) {
            result.setSpineUsable(false);
            result.addWarning("평가에 적합한 유효 요추 분절이 없습니다 (모든 분절 검수 필요 또는 수치 누락).");
            result.setAuditRationale("유효 요추 분절 없음으로 요추 판독 불가 판정.");
            return result;
        }

        // 2. Identify T-score discrepancy >= 1.0 (LUMBAR-ADJ-01, C2: BigDecimal precision)
        Map<SpineVertebra, String> adjacentDiscrepancyNotes = new EnumMap<>(SpineVertebra.class);
        Set<SpineVertebra> adjacentDiscrepantVertebrae = new HashSet<>();
        int discrepancyPairs = 0;

        for (int i = 0; i < evaluable.size(); i++) {
            for (int j = i + 1; j < evaluable.size(); j++) {
                SpineVertebra a = evaluable.get(i);
                SpineVertebra b = evaluable.get(j);
                Double tA = spineData.getVertebraScore(a).getTScore();
                Double tB = spineData.getVertebraScore(b).getTScore();
                if (tA != null && tB != null) {
                    // Compare the raw values: rounding each T to 0.1 before subtracting
                    // turns a true 0.95 gap (e.g. -1.00 vs -1.95) into a false 1.0.
                    BigDecimal diff = BigDecimal.valueOf(tA).subtract(BigDecimal.valueOf(tB)).abs();

                    boolean isAdjacent = Math.abs(a.ordinal() - b.ordinal()) == 1;

                    if (diff.compareTo(BigDecimal.valueOf(1.0)) >= 0) {
                        discrepancyPairs++;
                        if (isAdjacent) {
                            String note = String.format("인접 분절(%s T:%.1f vs %s T:%.1f) 간 편차 %.1f >= 1.0",
                                    a.getLabel(), tA, b.getLabel(), tB, diff.doubleValue());
                            adjacentDiscrepantVertebrae.add(a);
                            adjacentDiscrepantVertebrae.add(b);
                            adjacentDiscrepancyNotes.putIfAbsent(a, note);
                            adjacentDiscrepancyNotes.putIfAbsent(b, note);
                            result.addWarning(String.format("[심평원 심사주의] %s", note));
                        } else {
                            // Remote pair discrepancy
                            String note = String.format("원격 분절(%s T:%.1f vs %s T:%.1f) 간 편차 %.1f >= 1.0 (인접 편차 아님)",
                                    a.getLabel(), tA, b.getLabel(), tB, diff.doubleValue());
                            result.addWarning(String.format("[심사 주의] %s", note));
                        }
                    }
                }
            }
        }

        // 3. Determine excluded vertebrae (LUMBAR-EXCL-01, LUMBAR-EXCL-02, C3)
        Set<SpineVertebra> excluded = new HashSet<>();
        for (SpineVertebra v : evaluable) {
            LumbarClinicalFlag flag = flagsMap.get(v);
            boolean hasDetail = flag != null && flag.getDetail() != null && !flag.getDetail().isBlank();

            if (flag != null && flag.getReason() != null && flag.getReason().isJustifiesExclusion()) {
                // C3: If reason is T_SCORE_DISCREPANCY, verify that it actually has adjacent discrepancy >= 1.0
                if (flag.getReason() == LumbarExclusionReason.T_SCORE_DISCREPANCY) {
                    if (!adjacentDiscrepantVertebrae.contains(v)) {
                        result.setCutRiskAlert(true);
                        result.addWarning(String.format("[심평원 삭감 경고] %s 분절은 인접 분절 간 T-score 편차 >= 1.0 근거가 없어 편차 사유로 배제할 수 없습니다 (체리피킹 방지).", v.getLabel()));
                        continue;
                    }
                }

                if (hasDetail) {
                    excluded.add(v);
                    result.getExclusionFlags().put(v, flag);
                } else {
                    result.addWarning(String.format("[배제 보류] %s: 배제 상세 사유가 없어 배제하지 않음 (LUMBAR-EXCL-02)", v.getLabel()));
                }
            } else if (adjacentDiscrepantVertebrae.contains(v) && flag != null && flag.isUserSpecified()) {
                if (hasDetail) {
                    excluded.add(v);
                    result.getExclusionFlags().put(v, new LumbarClinicalFlag(v, LumbarExclusionReason.T_SCORE_DISCREPANCY, flag.getDetail(), true));
                } else {
                    result.addWarning(String.format("[배제 보류] %s: 배제 상세 사유가 없어 배제하지 않음 (LUMBAR-EXCL-02)", v.getLabel()));
                }
            }
        }

        Set<SpineVertebra> remaining = new HashSet<>(evaluable);
        remaining.removeAll(excluded);

        result.setIncludedVertebrae(remaining);
        result.setExcludedVertebrae(excluded);

        // 4. Check if spine is usable (LUMBAR-MIN-01: minimum 2 valid vertebrae required; if 3 or more excluded, cannot use spine)
        if (remaining.size() < 2 || excluded.size() >= 3) {
            result.setSpineUsable(false);
            result.addWarning(String.format("[심평원 삭감 기준] 적합 분절이 %d개로 최소 기준(2부위) 미달(배제 분절 %d개). 요추 결과는 진단/급여 기준으로 인정되지 않으며 대퇴골 기준으로 판정해야 합니다.",
                    remaining.size(), excluded.size()));
            result.setAuditRationale(String.format("요추 분절 중 3개 이상 배제 또는 2개 미만 유효(%d개 잔여)로 요추 판독 불가 판정.", remaining.size()));
            return result;
        }

        result.setSpineUsable(true);

        // 5. Calculate HIRA Notice 2025-132 mean values across all remaining valid vertebrae (LUMBAR-HIRA-2025)
        List<SpineVertebra> sortedRemaining = remaining.stream()
                .sorted(Comparator.comparingInt(SpineVertebra::ordinal))
                .toList();

        double sumT = 0.0;
        double sumBmd = 0.0;
        double sumZ = 0.0;
        int tCount = 0;
        int bmdCount = 0;
        int zCount = 0;

        for (SpineVertebra v : sortedRemaining) {
            BoneScore score = spineData.getVertebraScore(v);
            if (score != null) {
                if (score.getTScore() != null) {
                    sumT += score.getTScore();
                    tCount++;
                }
                if (score.getBmd() != null) {
                    sumBmd += score.getBmd();
                    bmdCount++;
                }
                if (score.getZScore() != null) {
                    sumZ += score.getZScore();
                    zCount++;
                }
            }
        }

        Double meanT = tCount > 0 ? round1(sumT / tCount) : null;
        Double meanBmd = bmdCount > 0 ? round3(sumBmd / bmdCount) : null;
        Double meanZ = zCount > 0 ? round1(sumZ / zCount) : null;

        result.setMeanTScore(meanT);
        result.setMeanBmd(meanBmd);
        result.setMeanZScore(meanZ);

        // Check for continuous standard combination from device report (LUMBAR-ISCD-01)
        SpineCombination recommendedCombo = findBestCombination(remaining, spineData);
        result.setSelectedCombination(recommendedCombo);

        String evaluatedScope;
        BoneScore compositeRowScore = null;
        if (recommendedCombo != null) {
            evaluatedScope = recommendedCombo.getLabel();
            compositeRowScore = spineData.getCombinationScore(recommendedCombo);
            if (compositeRowScore != null) {
                result.setReferenceCompositeScore(compositeRowScore);
            } else {
                // C5 / LS-12: Continuous combination exists, but composite row is missing from scan data
                result.addWarning(String.format("[임상 진단 주의] 연속 분절(%s)에 대한 장비 복합 행(Composite Row) 측정치를 찾을 수 없어 산술평균값으로 대체합니다.",
                        recommendedCombo.getLabel()));
            }
        } else {
            evaluatedScope = sortedRemaining.stream().map(SpineVertebra::getLabel).collect(Collectors.joining(", "));
            // LS-05, LS-06: Non-consecutive valid vertebrae warning
            result.addWarning(String.format("[심평원 공고 제2025-132호] 비연속 유효 분절(%s)의 T-score 평균값으로 산정됨 (장비 복합 행 없음).", evaluatedScope));
        }
        result.setEvaluatedScope(evaluatedScope);

        // C4, L-D3: Separate HIRA reimbursement mean score and ISCD clinical diagnostic score
        BoneScore meanScore = BoneScore.of(evaluatedScope, meanBmd, meanT, meanZ);
        result.setMeanScore(meanScore);

        Double finalBmd = (compositeRowScore != null && compositeRowScore.getBmd() != null)
                ? compositeRowScore.getBmd() : meanBmd;
        Double finalZ = (compositeRowScore != null && compositeRowScore.getZScore() != null)
                ? compositeRowScore.getZScore() : meanZ;
        // Clinical (ISCD, LUMBAR-ISCD-01) T: the device composite row T when present, otherwise the mean (fallback).
        // selectedScore is the clinical path, so its T is the clinical T. The HIRA arithmetic mean stays in
        // meanTScore / meanScore for reimbursement and reporting (L-D3).
        Double clinicalT = (compositeRowScore != null && compositeRowScore.getTScore() != null)
                ? compositeRowScore.getTScore() : meanT;
        BoneScore selectedScore = BoneScore.of(evaluatedScope, finalBmd, clinicalT, finalZ);
        result.setSelectedScore(selectedScore);

        // ISCD clinical diagnostic score prioritizes device composite row
        BoneScore clinicalDiagnosticScore = (compositeRowScore != null) ? compositeRowScore : meanScore;
        result.setClinicalDiagnosticScore(clinicalDiagnosticScore);
        result.setClinicalTScore(clinicalT);

        // L-D5 / LS-13: Warning when discrepancy between meanT and composite row T >= 0.2
        if (compositeRowScore != null && compositeRowScore.getTScore() != null && meanT != null) {
            BigDecimal bdCompT = BigDecimal.valueOf(compositeRowScore.getTScore()).setScale(1, RoundingMode.HALF_UP);
            BigDecimal bdMeanT = BigDecimal.valueOf(meanT).setScale(1, RoundingMode.HALF_UP);
            BigDecimal diffComp = bdCompT.subtract(bdMeanT).abs();
            if (diffComp.compareTo(BigDecimal.valueOf(0.2)) >= 0) {
                result.addWarning(String.format("[심사 주의] 산술평균 T-score(%.1f)와 장비 복합 행 T-score(%.1f) 간 편차(%.1f)가 0.2 이상입니다.",
                        meanT, compositeRowScore.getTScore(), diffComp.doubleValue()));
            }
        }

        // 6. Formulate Audit Rationale according to HIRA Notice 2025-132
        StringBuilder rationale = new StringBuilder();
        if (excluded.isEmpty()) {
            if (discrepancyPairs > 0) {
                rationale.append(String.format("분절 간 T-score 편차 1.0 이상이 %d건 있어 의사 확인이 필요함. 배제는 확정되지 않았으며 전체 %s T-score 평균값(%.1f)을 적용함.",
                        discrepancyPairs, evaluatedScope, meanT != null ? meanT : 0.0));
            } else {
                rationale.append(String.format("분절 간 T-score 편차 1.0 이상이 없고 배제 사유도 없어 전체 %s T-score 평균값(%.1f)을 적용함.",
                        evaluatedScope, meanT != null ? meanT : 0.0));
            }
        } else {
            rationale.append("배제 분절: ");
            for (SpineVertebra ex : excluded) {
                LumbarClinicalFlag f = result.getExclusionFlags().get(ex);
                String reasonDesc = (f != null && f.getReason() != null) ? f.getReason().getDescription() : "임상적 사유";
                String detail = (f != null && f.getDetail() != null) ? " (" + f.getDetail() + ")" : "";
                rationale.append(ex.getLabel()).append("[").append(reasonDesc).append(detail).append("] ");
            }
            rationale.append(String.format("-> 심평원 공고 제2025-132호 기준 유효 분절(%s) T-score 평균값(%.1f) 적용.",
                    evaluatedScope, meanT != null ? meanT : 0.0));
        }

        if (compositeRowScore != null) {
            rationale.append(String.format(" (장비 복합 행 %s T-score: %.1f 참고 첨부)",
                    recommendedCombo.getLabel(),
                    compositeRowScore.getTScore() != null ? compositeRowScore.getTScore() : 0.0));
        }
        result.setAuditRationale(rationale.toString());

        return result;
    }

    /**
     * Verifies if a user's manual selection of a lumbar combination is clinically justified or cherry-picking.
     */
    public boolean validateCustomSelection(SpineCombination customCombo, LumbarEvaluationResult evalResult) {
        if (customCombo == null || evalResult == null) return false;

        // If user wants full L1-L4 and spine is usable without mandatory flags
        if (customCombo == SpineCombination.L1_L4 && evalResult.isSpineUsable()) {
            return true;
        }

        // Check if any excluded vertebra in customCombo has documented justification
        Set<SpineVertebra> excludedBySelection = new HashSet<>(SpineVertebra.allLevels());
        excludedBySelection.removeAll(customCombo.getIncludedVertebrae());

        for (SpineVertebra v : excludedBySelection) {
            if (!evalResult.getExclusionFlags().containsKey(v)) {
                // Vertebra excluded without justification!
                evalResult.setCutRiskAlert(true);
                evalResult.addWarning(String.format("[심평원 삭감 경고] %s 분절이 배제 사유(편차 >= 1.0, 골절, 퇴행성 등) 없이 임의 배제되었습니다. T-score 낮은 분절만 임의 선택 시 전액 삭감될 수 있습니다.", v.getLabel()));
                return false;
            }
        }

        return true;
    }

    private SpineCombination findBestCombination(Set<SpineVertebra> remaining, LumbarSpineData spineData) {
        if (remaining.containsAll(Set.of(SpineVertebra.L1, SpineVertebra.L2, SpineVertebra.L3, SpineVertebra.L4))) {
            return SpineCombination.L1_L4;
        }
        if (remaining.equals(Set.of(SpineVertebra.L1, SpineVertebra.L2, SpineVertebra.L3))) {
            return SpineCombination.L1_L3;
        }
        if (remaining.equals(Set.of(SpineVertebra.L2, SpineVertebra.L3, SpineVertebra.L4))) {
            return SpineCombination.L2_L4;
        }
        if (remaining.equals(Set.of(SpineVertebra.L1, SpineVertebra.L2))) {
            return SpineCombination.L1_L2;
        }
        if (remaining.equals(Set.of(SpineVertebra.L2, SpineVertebra.L3))) {
            return SpineCombination.L2_L3;
        }
        if (remaining.equals(Set.of(SpineVertebra.L3, SpineVertebra.L4))) {
            return SpineCombination.L3_L4;
        }

        return null;
    }

    private static Double round1(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    private static Double round3(double value) {
        return BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).doubleValue();
    }
}
