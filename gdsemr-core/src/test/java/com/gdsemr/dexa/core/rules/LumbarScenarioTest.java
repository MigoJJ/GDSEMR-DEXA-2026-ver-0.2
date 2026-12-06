package com.gdsemr.dexa.core.rules;

import com.gdsemr.dexa.core.model.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 종합 요추 평가 시나리오 테스트 (Milestone L: LS-01 ~ LS-14 및 C1~C6 회귀 검증).
 * 규칙 ID 매핑: docs/RULES.md (단일 진실의 원천)
 */
class LumbarScenarioTest {

    private final LumbarSpineRuleEngine engine = new LumbarSpineRuleEngine();

    private LumbarSpineData createBaselineSpine() {
        LumbarSpineData spine = new LumbarSpineData();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.788, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.874, -2.1, -0.5));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.931, -2.2, -0.6));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.845, -2.8, -1.0));

        spine.setCombinationScore(SpineCombination.L1_L4, BoneScore.of("L1-L4", 0.861, -2.4, -0.7));
        spine.setCombinationScore(SpineCombination.L1_L3, BoneScore.of("L1-L3", 0.864, -2.2, -0.6));
        spine.setCombinationScore(SpineCombination.L1_L2, BoneScore.of("L1-L2", 0.831, -2.3, -0.6));
        spine.setCombinationScore(SpineCombination.L2_L4, BoneScore.of("L2-L4", 0.883, -2.4, -0.7));
        spine.setCombinationScore(SpineCombination.L3_L4, BoneScore.of("L3-L4", 0.888, -2.5, -0.8));
        return spine;
    }

    @Test
    @DisplayName("LS-01 [LUMBAR-BASE-01, LUMBAR-HIRA-2025]: 정상 4부위(L1-L4)는 산술평균으로 평가되며 L1-L4 복합 행 참고 첨부")
    void testLS01_AllFourVertebraeValid() {
        LumbarSpineData spine = createBaselineSpine();
        LumbarEvaluationResult result = engine.evaluate(spine, null);

        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getIncludedVertebrae()).containsExactlyInAnyOrder(
                SpineVertebra.L1, SpineVertebra.L2, SpineVertebra.L3, SpineVertebra.L4);
        assertThat(result.getExcludedVertebrae()).isEmpty();
        // Mean T: (-2.4 + -2.1 + -2.2 + -2.8) / 4 = -2.375 -> rounded = -2.4
        assertThat(result.getMeanTScore()).isEqualTo(-2.4);
        assertThat(result.getSelectedCombination()).isEqualTo(SpineCombination.L1_L4);
        assertThat(result.getReferenceCompositeScore()).isNotNull();
        assertThat(result.getReferenceCompositeScore().getTScore()).isEqualTo(-2.4);
    }

    @Test
    @DisplayName("LS-02 [LUMBAR-HIRA-2025, LUMBAR-ISCD-01]: L4 골절 배제 시 L1-L3 유효, 복합 행 L1-L3 참고 첨부")
    void testLS02_L1ToL3ValidWithL4Excluded() {
        LumbarSpineData spine = createBaselineSpine();
        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L4, LumbarExclusionReason.COMPRESSION_FRACTURE, "L4 압박 골절", true)
        );

        LumbarEvaluationResult result = engine.evaluate(spine, flags);

        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getIncludedVertebrae()).containsExactlyInAnyOrder(
                SpineVertebra.L1, SpineVertebra.L2, SpineVertebra.L3);
        assertThat(result.getExcludedVertebrae()).containsExactly(SpineVertebra.L4);
        // Mean T: (-2.4 + -2.1 + -2.2) / 3 = -2.233... -> rounded = -2.2
        assertThat(result.getMeanTScore()).isEqualTo(-2.2);
        assertThat(result.getSelectedCombination()).isEqualTo(SpineCombination.L1_L3);
        assertThat(result.getReferenceCompositeScore()).isNotNull();
        assertThat(result.getReferenceCompositeScore().getTScore()).isEqualTo(-2.2);
    }

    @Test
    @DisplayName("LS-03 [LUMBAR-HIRA-2025]: L2 배제 시 L1, L3, L4 3개 분절 유효, 비연속으로 장비 복합 행 없음 경고")
    void testLS03_L1_L3_L4ValidWithL2Excluded() {
        LumbarSpineData spine = createBaselineSpine();
        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L2, LumbarExclusionReason.HARDWARE_ARTIFACT, "L2 골시멘트 성형술", true)
        );

        LumbarEvaluationResult result = engine.evaluate(spine, flags);

        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getIncludedVertebrae()).containsExactlyInAnyOrder(
                SpineVertebra.L1, SpineVertebra.L3, SpineVertebra.L4);
        // Mean T: (-2.4 + -2.2 + -2.8) / 3 = -2.466... -> rounded = -2.5
        assertThat(result.getMeanTScore()).isEqualTo(-2.5);
        assertThat(result.getSelectedCombination()).isNull();
        assertThat(result.getReferenceCompositeScore()).isNull();
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("비연속 유효 분절(L1, L3, L4)의 T-score 평균값으로 산정됨"));
    }

    @Test
    @DisplayName("LS-04 [LUMBAR-HIRA-2025, LUMBAR-ISCD-01]: L3, L4 배제 시 L1, L2 2개 분절 유효, 복합 행 L1-L2 참고 첨부")
    void testLS04_L1_L2ValidWithL3_L4Excluded() {
        LumbarSpineData spine = createBaselineSpine();
        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L3, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L3 골극 형성", true),
                new LumbarClinicalFlag(SpineVertebra.L4, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L4 관절돌기 비대", true)
        );

        LumbarEvaluationResult result = engine.evaluate(spine, flags);

        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getIncludedVertebrae()).containsExactlyInAnyOrder(SpineVertebra.L1, SpineVertebra.L2);
        // Mean T: (-2.4 + -2.1) / 2 = -2.25 -> rounded = -2.3
        assertThat(result.getMeanTScore()).isEqualTo(-2.3);
        assertThat(result.getSelectedCombination()).isEqualTo(SpineCombination.L1_L2);
        assertThat(result.getReferenceCompositeScore()).isNotNull();
    }

    @Test
    @DisplayName("LS-05 [LUMBAR-HIRA-2025]: L2, L4 배제 시 L1, L3 비연속 분절 평균 산출 및 비연속 경고")
    void testLS05_L1_L3NonContiguousValid() {
        LumbarSpineData spine = createBaselineSpine();
        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L2, LumbarExclusionReason.HARDWARE_ARTIFACT, "L2 보형물", true),
                new LumbarClinicalFlag(SpineVertebra.L4, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L4 퇴행성", true)
        );

        LumbarEvaluationResult result = engine.evaluate(spine, flags);

        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getIncludedVertebrae()).containsExactlyInAnyOrder(SpineVertebra.L1, SpineVertebra.L3);
        // Mean T: (-2.4 + -2.2) / 2 = -2.3
        assertThat(result.getMeanTScore()).isEqualTo(-2.3);
        assertThat(result.getSelectedCombination()).isNull();
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("비연속 유효 분절(L1, L3)의 T-score 평균값으로 산정됨"));
    }

    @Test
    @DisplayName("LS-06 [LUMBAR-HIRA-2025]: L2, L3 배제 시 L1, L4 비연속 분절 평균 산출 및 비연속 경고")
    void testLS06_L1_L4NonContiguousValid() {
        LumbarSpineData spine = createBaselineSpine();
        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L2, LumbarExclusionReason.HARDWARE_ARTIFACT, "L2 수술", true),
                new LumbarClinicalFlag(SpineVertebra.L3, LumbarExclusionReason.HARDWARE_ARTIFACT, "L3 수술", true)
        );

        LumbarEvaluationResult result = engine.evaluate(spine, flags);

        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getIncludedVertebrae()).containsExactlyInAnyOrder(SpineVertebra.L1, SpineVertebra.L4);
        // Mean T: (-2.4 + -2.8) / 2 = -2.6
        assertThat(result.getMeanTScore()).isEqualTo(-2.6);
        assertThat(result.getSelectedCombination()).isNull();
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("비연속 유효 분절(L1, L4)의 T-score 평균값으로 산정됨"));
    }

    @Test
    @DisplayName("LS-07 [LUMBAR-MIN-01]: 3부위(L1, L3, L4) 배제되어 L2 1개만 남은 경우 요추 판독 불가 판정")
    void testLS07_SingleRemainingVertebraUnusable() {
        LumbarSpineData spine = createBaselineSpine();
        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L1, LumbarExclusionReason.COMPRESSION_FRACTURE, "L1 압박 골절", true),
                new LumbarClinicalFlag(SpineVertebra.L3, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L3 퇴행성 변화", true),
                new LumbarClinicalFlag(SpineVertebra.L4, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L4 퇴행성 변화", true)
        );

        LumbarEvaluationResult result = engine.evaluate(spine, flags);

        assertThat(result.isSpineUsable()).isFalse();
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("적합 분절이 1개로 최소 기준(2부위) 미달"));
        assertThat(result.getAuditRationale()).contains("요추 분절 중 3개 이상 배제 또는 2개 미만 유효(1개 잔여)로 요추 판독 불가 판정.");
    }

    @Test
    @DisplayName("LS-08 [LUMBAR-MIN-01]: 유효 분절이 0개인 경우 요추 판독 불가 판정")
    void testLS08_NoRemainingVertebrae() {
        LumbarSpineData spine = createBaselineSpine();
        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L1, LumbarExclusionReason.COMPRESSION_FRACTURE, "L1 골절", true),
                new LumbarClinicalFlag(SpineVertebra.L2, LumbarExclusionReason.HARDWARE_ARTIFACT, "L2 보형물", true),
                new LumbarClinicalFlag(SpineVertebra.L3, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L3 퇴행성", true),
                new LumbarClinicalFlag(SpineVertebra.L4, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L4 퇴행성", true)
        );

        LumbarEvaluationResult result = engine.evaluate(spine, flags);

        assertThat(result.isSpineUsable()).isFalse();
        assertThat(result.getAuditRationale()).contains("요추 판독 불가");
    }

    @Test
    @DisplayName("LS-09 [LUMBAR-ADJ-01, C2]: 편차 정확히 1.0인 모든 0.1단위 쌍(60개)에서 부동소수점 오차 없이 경고 발생 검증")
    void testLS09_ExactOnePointZeroDiscrepancyPrecision() {
        // Test all 60 boundary pairs where diff is exactly 1.0 in 0.1 steps between -4.0 and 2.0
        for (int i = -40; i <= 20; i++) {
            double t1 = i / 10.0;
            double t2 = (i + 10) / 10.0;

            LumbarSpineData spine = new LumbarSpineData();
            spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.8, t1, -1.0));
            spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.9, t2, 0.0));

            LumbarEvaluationResult result = engine.evaluate(spine, null);

            assertThat(result.getWarnings())
                    .as("Discrepancy warning should be raised for exact diff 1.0 between %.1f and %.1f", t1, t2)
                    .anyMatch(w -> w.contains("편차 1.0 >= 1.0"));
        }
    }

    @Test
    @DisplayName("LS-10 [LUMBAR-ADJ-01, LUMBAR-EXCL-01]: 편차 1.1인 경우 경고 발생 및 사용자 확인 시에만 배제 인정")
    void testLS10_DiscrepancyOnePointOneConfirmationWorkflow() {
        LumbarSpineData spine = new LumbarSpineData();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.788, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 1.050, -1.3, 0.2)); // Diff = 1.1 >= 1.0
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.931, -2.2, -0.7));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.845, -2.5, -1.0));

        // 1. Without confirmation: warning exists, but not excluded
        LumbarEvaluationResult eval1 = engine.evaluate(spine, null);
        assertThat(eval1.isSpineUsable()).isTrue();
        assertThat(eval1.getExcludedVertebrae()).isEmpty();
        assertThat(eval1.getWarnings()).anyMatch(w -> w.contains("편차 1.1 >= 1.0"));

        // 2. With confirmation and detail: L2 excluded
        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L2, LumbarExclusionReason.T_SCORE_DISCREPANCY, "L1과 편차 1.1로 배제 확인", true)
        );
        LumbarEvaluationResult eval2 = engine.evaluate(spine, flags);
        assertThat(eval2.getExcludedVertebrae()).containsExactly(SpineVertebra.L2);
        assertThat(eval2.getIncludedVertebrae()).containsExactlyInAnyOrder(
                SpineVertebra.L1, SpineVertebra.L3, SpineVertebra.L4);
    }

    @Test
    @DisplayName("LS-11 [LUMBAR-ISCD-01]: 장비 복합 행 매칭 시 referenceCompositeScore 및 clinicalDiagnosticScore에 반영")
    void testLS11_CompositeRowPreservedInClinicalScore() {
        LumbarSpineData spine = createBaselineSpine();
        LumbarEvaluationResult result = engine.evaluate(spine, null);

        assertThat(result.getReferenceCompositeScore()).isNotNull();
        assertThat(result.getReferenceCompositeScore().getTScore()).isEqualTo(-2.4);
        assertThat(result.getClinicalDiagnosticScore()).isNotNull();
        assertThat(result.getClinicalDiagnosticScore().getTScore()).isEqualTo(-2.4);
        assertThat(result.getClinicalTScore()).isEqualTo(-2.4);
    }

    @Test
    @DisplayName("LS-12 [LUMBAR-ISCD-01, C5]: 연속 분절 조합이나 스캔 데이터에 장비 복합 행이 없는 경우 경고 안내")
    void testLS12_MissingCompositeRowInContinuousCombinationRaisesWarning() {
        LumbarSpineData spine = new LumbarSpineData();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.788, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.874, -2.1, -0.5));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.931, -2.2, -0.6));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.845, -2.8, -1.0));
        // Note: NO combination scores added!

        LumbarEvaluationResult result = engine.evaluate(spine, null);

        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getSelectedCombination()).isEqualTo(SpineCombination.L1_L4);
        assertThat(result.getReferenceCompositeScore()).isNull();
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("장비 복합 행(Composite Row) 측정치를 찾을 수 없어 산술평균값으로 대체"));
    }

    @Test
    @DisplayName("LS-13 [L-D5]: 산술평균과 장비 복합 행 T-score 차이가 0.2 이상이면 심사 주의 경고 발생")
    void testLS13_MeanAndCompositeDiscrepancyWarning() {
        LumbarSpineData spine = new LumbarSpineData();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.788, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.874, -2.0, -0.5));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.931, -2.2, -0.6));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.845, -2.6, -1.0));
        // Arithmetic mean: (-2.4 + -2.0 + -2.2 + -2.6) / 4 = -2.3

        // Device composite row is -2.6 (diff = 0.3 >= 0.2)
        spine.setCombinationScore(SpineCombination.L1_L4, BoneScore.of("L1-L4", 0.850, -2.6, -0.9));

        LumbarEvaluationResult result = engine.evaluate(spine, null);

        assertThat(result.getMeanTScore()).isEqualTo(-2.3);
        assertThat(result.getReferenceCompositeScore().getTScore()).isEqualTo(-2.6);
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("산술평균 T-score(-2.3)와 장비 복합 행 T-score(-2.6) 간 편차(0.3)가 0.2 이상입니다"));
    }

    @Test
    @DisplayName("LS-14 [LUMBAR-REVIEW-01, C1]: 판독 오류(REQUIRES_REVIEW 또는 T=null) 분절은 유효 분절에서 제외되며 최소 2부위 미달 시 사용 불가")
    void testLS14_ReviewOrMissingTScoreExcludedFromValidVertebrae() {
        LumbarSpineData spine = new LumbarSpineData();
        // L1 is valid (-2.5)
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.788, -2.5, -0.8));

        // L2 has REQUIRES_REVIEW flag
        BoneScore l2Review = BoneScore.of("L2", 0.874, -2.1, -0.5);
        l2Review.setConfidenceLevel(ConfidenceLevel.REQUIRES_REVIEW);
        l2Review.addNote("L2 글리프 판독 실패");
        spine.setVertebraScore(SpineVertebra.L2, l2Review);

        // L3 has null T-score
        BoneScore l3NullT = BoneScore.of("L3", 0.931, null, -0.6);
        spine.setVertebraScore(SpineVertebra.L3, l3NullT);

        // L4 not measured

        LumbarEvaluationResult result = engine.evaluate(spine, null);

        // Evaluatable vertebra is only L1 (1 vertebra) -> Spine must NOT be usable!
        assertThat(result.isSpineUsable()).isFalse();
        assertThat(result.hasUnreviewedVertebrae()).isTrue();
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("L2 부위 수치에 신뢰도 검수 플래그"));
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("L3 부위 T-score 수치가 누락되어 평가 대상에서 제외"));
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("적합 분절이 1개로 최소 기준(2부위) 미달"));
    }

    @Test
    @DisplayName("C3 회귀 검증: 편차가 없는 분절에 T_SCORE_DISCREPANCY 사유 입력 시 배제 거부 및 삭감 경고 발생")
    void testC3_CherryPickingDiscrepancyRejection() {
        LumbarSpineData spine = new LumbarSpineData();
        // L1: -2.4, L2: -2.3, L3: -2.2, L4: -2.5 (No pair has diff >= 1.0)
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.788, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.874, -2.3, -0.5));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.931, -2.2, -0.6));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.845, -2.5, -1.0));

        // Attempting to exclude L2 with T_SCORE_DISCREPANCY without any actual discrepancy
        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L2, LumbarExclusionReason.T_SCORE_DISCREPANCY, "임의로 편차 사유 주장", true)
        );

        LumbarEvaluationResult result = engine.evaluate(spine, flags);

        // Exclusion must be rejected!
        assertThat(result.getExcludedVertebrae()).isEmpty();
        assertThat(result.getIncludedVertebrae()).contains(SpineVertebra.L2);
        assertThat(result.isCutRiskAlert()).isTrue();
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("L2 분절은 인접 분절 간 T-score 편차 >= 1.0 근거가 없어 편차 사유로 배제할 수 없습니다"));
    }

    @Test
    @DisplayName("LS-15 [LUMBAR-ADJ-01, C2 회귀]: 원값 편차 0.95(예: -1.00 vs -1.95)는 반올림으로 1.0이 되지 않으므로 편차 경고 없음")
    void testLS15_SubThresholdGapNotInflatedByRounding() {
        LumbarSpineData spine = new LumbarSpineData();
        // Raw gaps: L1-L2 0.95, L1-L3 0.95, L1-L4 0.90, L2-L4 0.05, L3-L4 0.05, L2-L3 0.00 -> all < 1.0
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.8, -1.00, -0.5));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.8, -1.95, -0.5));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.8, -1.95, -0.5));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.8, -1.90, -0.5));

        LumbarEvaluationResult result = engine.evaluate(spine, null);

        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getWarnings()).noneMatch(w -> w.contains("편차"));
        assertThat(result.getExcludedVertebrae()).isEmpty();
    }
}
