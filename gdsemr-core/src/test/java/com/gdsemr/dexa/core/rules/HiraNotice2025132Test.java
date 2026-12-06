package com.gdsemr.dexa.core.rules;

import com.gdsemr.dexa.core.model.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for HIRA Notice 2025-132 (건강보험심사평가원 공고 제2025-132호):
 * 1. 4부위(L1～L4) T-score의 평균값으로 평가하는 것을 원칙으로 함.
 * 2. 평가에 적합한 요추가 최소 2부위 이상이어야 하며, 3부위 이상 배제한 경우 요추 골밀도 측정결과를 사용할 수 없음.
 * 3. 명확한 배제 사유(골절, 퇴행성 변화, 주변 요추와 T-score 차이 >= 1.0, 보형물 등 구조적변화)가 없는 요추는 임의 배제 불가.
 * 4. 사유 충족 분절을 배제한 후 유효 분절의 T-score 평균값으로 평가하며, 장비 복합 행은 참고치로 병행 첨부함.
 */
class HiraNotice2025132Test {

    private final LumbarSpineRuleEngine spineEngine = new LumbarSpineRuleEngine();
    private final DxaInterpretationEngine interpretationEngine = new DxaInterpretationEngine();

    @Test
    @DisplayName("공고 제2025-132호 예시: L3, L4 퇴행성 변화로 배제 시 L1, L2 T-score 평균값으로 평가하고 복합 행을 참고 첨부함")
    void testHiraNoticeOfficialExampleL3L4Excluded() {
        LumbarSpineData spine = new LumbarSpineData();
        // L1: -2.4, L2: -2.1, L3: -1.2 (퇴행성 골극으로 높음), L4: -1.0 (퇴행성 골극으로 높음)
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.788, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.874, -2.1, -0.5));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 1.050, -1.2, 0.1));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 1.100, -1.0, 0.3));

        // Device composite rows
        spine.setCombinationScore(SpineCombination.L1_L4, BoneScore.of("L1-L4", 0.953, -1.7, -0.2));
        spine.setCombinationScore(SpineCombination.L1_L2, BoneScore.of("L1-L2", 0.831, -2.2, -0.6));

        // Doctor flags L3 and L4 with degenerative change
        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L3, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L3 단순방사선상 퇴행성 골극 형성 소견", true),
                new LumbarClinicalFlag(SpineVertebra.L4, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L4 관절돌기 비대 및 퇴행성 경화 소견", true)
        );

        LumbarEvaluationResult result = spineEngine.evaluate(spine, flags);

        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getIncludedVertebrae()).containsExactlyInAnyOrder(SpineVertebra.L1, SpineVertebra.L2);
        assertThat(result.getExcludedVertebrae()).containsExactlyInAnyOrder(SpineVertebra.L3, SpineVertebra.L4);

        // Arithmetic mean: (-2.4 + -2.1) / 2 = -2.25 -> rounded to 1 decimal place = -2.3
        assertThat(result.getMeanTScore()).isEqualTo(-2.3);              // HIRA arithmetic mean (reimbursement)
        assertThat(result.getSelectedScore().getTScore()).isEqualTo(-2.2); // clinical T = composite row (WHO path)

        // Attached device composite row L1-L2 (-2.2) is preserved as reference
        assertThat(result.getSelectedCombination()).isEqualTo(SpineCombination.L1_L2);
        assertThat(result.getReferenceCompositeScore()).isNotNull();
        assertThat(result.getReferenceCompositeScore().getTScore()).isEqualTo(-2.2);

        // Audit rationale contains official HIRA Notice reference
        assertThat(result.getAuditRationale()).contains("공고 제2025-132호");
        assertThat(result.getAuditRationale()).contains("장비 복합 행 L1-L2 T-score: -2.2 참고 첨부");
    }

    @Test
    @DisplayName("공고 제2025-132호 원칙: 정상 4부위(L1-L4)는 산술평균으로 평가되며 장비 복합 행이 참고 첨부됨")
    void testBaselineFourLevelsMeanEvaluation() {
        LumbarSpineData spine = new LumbarSpineData();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.788, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.874, -2.1, -0.5));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.931, -2.2, -0.6));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.845, -2.8, -1.0));
        spine.setCombinationScore(SpineCombination.L1_L4, BoneScore.of("L1-L4", 0.861, -2.4, -0.7));

        LumbarEvaluationResult result = spineEngine.evaluate(spine, null);

        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getIncludedVertebrae()).containsExactlyInAnyOrder(
                SpineVertebra.L1, SpineVertebra.L2, SpineVertebra.L3, SpineVertebra.L4);

        // Sum: -2.4 + -2.1 + -2.2 + -2.8 = -9.5 / 4 = -2.375 -> rounded = -2.4
        assertThat(result.getMeanTScore()).isEqualTo(-2.4);
        assertThat(result.getSelectedScore().getTScore()).isEqualTo(-2.4);
        assertThat(result.getReferenceCompositeScore()).isNotNull();
        assertThat(result.getReferenceCompositeScore().getTScore()).isEqualTo(-2.4);
        assertThat(result.getSelectedCombination()).isEqualTo(SpineCombination.L1_L4);
    }

    @Test
    @DisplayName("공고 제2025-132호 비연속 분절: L2, L4 배제 시 L1, L3 유효 분절의 평균값으로 평가됨 (장비 복합 행 없어도 평가 가능)")
    void testNonContiguousValidLevelsEvaluated() {
        LumbarSpineData spine = new LumbarSpineData();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.780, -2.6, -0.8));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 1.020, -1.1, 0.3));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.790, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 1.050, -0.9, 0.4));

        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L2, LumbarExclusionReason.HARDWARE_ARTIFACT, "L2 척추체 골시멘트 성형술 부위", true),
                new LumbarClinicalFlag(SpineVertebra.L4, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L4 심한 추간판 협착 및 퇴행성 골극", true)
        );

        LumbarEvaluationResult result = spineEngine.evaluate(spine, flags);

        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getIncludedVertebrae()).containsExactlyInAnyOrder(SpineVertebra.L1, SpineVertebra.L3);
        assertThat(result.getSelectedCombination()).isNull(); // Non-contiguous, no standard combination
        assertThat(result.getReferenceCompositeScore()).isNull();

        // Mean of L1(-2.6) and L3(-2.4) = -2.5
        assertThat(result.getMeanTScore()).isEqualTo(-2.5);
        assertThat(result.getSelectedScore().getTScore()).isEqualTo(-2.5);
        assertThat(result.getEvaluatedScope()).isEqualTo("L1, L3");
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("비연속 유효 분절(L1, L3)의 T-score 평균값으로 산정됨"));
    }

    @Test
    @DisplayName("공고 제2025-132호 요추 3부위 이상 배제 시: 요추 골밀도 사용 불가 및 대퇴골 기준 단독 판정")
    void testThreeVertebraeExcludedFallsBackToFemur() {
        DxaScanData scanData = new DxaScanData();

        PatientInfo patient = new PatientInfo();
        patient.setPatientId("PT-10001");
        patient.setAgeYears(65.0);
        patient.setSex("F");
        patient.setPostmenopausal(true);
        scanData.setPatient(patient);

        LumbarSpineData spine = new LumbarSpineData();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.800, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.850, -2.2, -0.6));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.860, -2.1, -0.5));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.820, -2.5, -0.8));
        scanData.setLumbarSpine(spine);

        FemurData femur = new FemurData();
        femur.setNeck(BoneScore.of("Neck", 0.630, -2.6, -1.0));
        femur.setTotal(BoneScore.of("Total", 0.700, -2.2, -0.8));
        scanData.setFemur(femur);

        // Exclude 3 levels: L1, L2, L3
        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L1, LumbarExclusionReason.COMPRESSION_FRACTURE, "L1 압박골절", true),
                new LumbarClinicalFlag(SpineVertebra.L2, LumbarExclusionReason.HARDWARE_ARTIFACT, "L2 보형물", true),
                new LumbarClinicalFlag(SpineVertebra.L3, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L3 퇴행성 골극", true)
        );

        OverallDxaDiagnosis diagnosis = interpretationEngine.interpret(scanData, flags, null, LocalDate.now());

        // Spine is unusable (< 2 remaining)
        assertThat(diagnosis.getLumbarEvaluation().isSpineUsable()).isFalse();

        // Worst diagnosis falls back to Femur Neck (-2.6)
        assertThat(diagnosis.getWorstRegion()).isEqualTo("Femur Neck");
        assertThat(diagnosis.getWorstTScore()).isEqualTo(-2.6);
        assertThat(diagnosis.getWhoClassification()).isEqualTo(WhoClassification.OSTEOPOROSIS);
        assertThat(diagnosis.isHiraReimbursementEligible()).isTrue();
        assertThat(diagnosis.getClinicalSummaryPoints()).anyMatch(p -> p.contains("요추 분절 심사기준 미달로 대퇴골 단독 기준으로 종합 진단함"));
    }

    @Test
    @DisplayName("임상 진단(WHO)은 복합 행 T, 급여 판정은 심평원 산술평균 T를 사용하며 두 값이 분리되어 보고됨")
    void testClinicalWhoUsesCompositeWhileReimbursementUsesHiraMean() {
        DxaScanData scanData = new DxaScanData();

        PatientInfo patient = new PatientInfo();
        patient.setPatientId("PT-10002");
        patient.setAgeYears(68.0);
        patient.setSex("F");
        patient.setPostmenopausal(true);
        scanData.setPatient(patient);

        // Valid mean of L1-L4 = (-2.4 - 2.2 - 2.1 - 2.5) / 4 = -2.3 (HIRA), composite row L1-L4 = -2.7 (clinical)
        LumbarSpineData spine = new LumbarSpineData();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.800, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.850, -2.2, -0.6));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.860, -2.1, -0.5));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.820, -2.5, -0.8));
        spine.setCombinationScore(SpineCombination.L1_L4, BoneScore.of("L1-L4", 0.840, -2.7, -0.9));
        scanData.setLumbarSpine(spine);

        FemurData femur = new FemurData();
        femur.setNeck(BoneScore.of("Neck", 0.700, -2.0, -0.6));
        femur.setTotal(BoneScore.of("Total", 0.760, -2.0, -0.5));
        scanData.setFemur(femur);

        OverallDxaDiagnosis diagnosis = interpretationEngine.interpret(scanData, null, null, LocalDate.now());

        // Clinical path: composite T -2.7 drives WHO class and worst T
        assertThat(diagnosis.getLumbarEvaluation().getSelectedScore().getTScore()).isEqualTo(-2.7);
        assertThat(diagnosis.getLumbarEvaluation().getClinicalTScore()).isEqualTo(-2.7);
        assertThat(diagnosis.getWorstTScore()).isEqualTo(-2.7);
        assertThat(diagnosis.getWhoClassification()).isEqualTo(WhoClassification.OSTEOPOROSIS);

        // HIRA path: arithmetic mean -2.3 is kept and used for reimbursement (femur -2.0 is higher)
        assertThat(diagnosis.getLumbarEvaluation().getMeanTScore()).isEqualTo(-2.3);
        assertThat(diagnosis.getHiraReimbursementTScore()).isEqualTo(-2.3);
        assertThat(diagnosis.isHiraReimbursementEligible()).isFalse();
        assertThat(diagnosis.getDraftReportText()).contains("심평원 기준 T-score: -2.3");
    }

    @Test
    @DisplayName("소견서(Draft Report)에 심평원 공고 제2025-132호 평균값과 장비 복합 행 참고치가 모두 출력됨")
    void testDraftReportContainsBothHiraMeanAndCompositeReference() {
        DxaScanData scanData = new DxaScanData();

        PatientInfo patient = new PatientInfo();
        patient.setPatientId("PT-10002");
        patient.setName("홍길동");
        patient.setAgeYears(71.0);
        patient.setSex("F");
        patient.setPostmenopausal(true);
        scanData.setPatient(patient);

        DxaExamInfo exam = new DxaExamInfo();
        exam.setExamDate(LocalDate.of(2026, 12, 1));
        exam.setEquipmentModel("Lunar DPX");
        exam.setManufacturer("GE Healthcare");
        exam.setHospitalName("참사랑내과");
        scanData.setExam(exam);

        LumbarSpineData spine = new LumbarSpineData();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.788, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.874, -2.1, -0.5));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.931, -2.2, -0.6));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.845, -2.8, -1.0));
        spine.setCombinationScore(SpineCombination.L1_L3, BoneScore.of("L1-L3", 0.864, -2.2, -0.6));
        scanData.setLumbarSpine(spine);

        FemurData femur = new FemurData();
        femur.setNeck(BoneScore.of("Neck", 0.636, -2.5, -1.1));
        femur.setTotal(BoneScore.of("Total", 0.694, -2.3, -0.9));
        scanData.setFemur(femur);

        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L4, LumbarExclusionReason.COMPRESSION_FRACTURE, "L4 압박골절 소견", true)
        );

        OverallDxaDiagnosis diagnosis = interpretationEngine.interpret(scanData, flags, null, LocalDate.now());

        String report = diagnosis.getDraftReportText();
        assertThat(report).contains("요추 심사 평가치 (L1-L3): BMD 0.864 g/cm², T-score -2.2 (심평원 공고 제2025-132호 산술평균)");
        assertThat(report).contains("[요추 임상 진단 T (ISCD)]: -2.2");
        assertThat(report).contains("[장비 복합 행 참고치 (L1-L3)]: BMD 0.864 g/cm², T-score -2.2");
        assertThat(report).contains("L4[압박 골절 (Compression Fracture) (L4 압박골절 소견)]");
    }

    @Test
    @DisplayName("분절 수치에 REQUIRES_REVIEW 플래그가 있는 경우 경고 및 검수 안내 발생")
    void testVertebraRequiresReviewFlagWarning() {
        LumbarSpineData spine = new LumbarSpineData();
        BoneScore l1Score = BoneScore.of("L1", 0.788, -2.4, -0.7);
        l1Score.setConfidenceLevel(ConfidenceLevel.REQUIRES_REVIEW);
        l1Score.addNote("L1 글리프 인식 불완전: 수동 검수 필요");

        spine.setVertebraScore(SpineVertebra.L1, l1Score);
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.874, -2.1, -0.5));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.931, -2.2, -0.6));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.845, -2.8, -1.0));
        spine.setCombinationScore(SpineCombination.L1_L4, BoneScore.of("L1-L4", 0.861, -2.4, -0.7));

        LumbarEvaluationResult result = spineEngine.evaluate(spine, null);

        // Spine is still computed, but warning is added
        assertThat(result.isSpineUsable()).isTrue();
        assertThat(result.getMeanTScore()).isEqualTo(-2.4);
        assertThat(result.getWarnings()).anyMatch(w -> w.contains("L1 부위 수치에 신뢰도 검수 플래그가 있습니다"));
    }
}
