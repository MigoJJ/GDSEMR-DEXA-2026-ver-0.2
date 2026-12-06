package com.gdsemr.dexa.core.rules;

import com.gdsemr.dexa.core.model.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DxaInterpretationEngineTest {

    private final DxaInterpretationEngine engine = new DxaInterpretationEngine();

    @Test
    @DisplayName("Full interpretation test with yay.pdf exact clinical values")
    void testYayPdfInterpretation() {
        DxaScanData scanData = new DxaScanData();

        // 1. Patient & Exam Info
        PatientInfo patient = new PatientInfo("000000-0000000", "환자A", LocalDate.of(1967, 1, 1), 59.8, "Female", 158.0, 41.0, "Asian");
        DxaExamInfo exam = new DxaExamInfo(LocalDate.of(2026, 11, 16), "Lunar DPX", "GE Healthcare", "지디스내과");
        patient.setPostmenopausal(true);  // SCORE-SEL-01: T-score basis requires menopausal status
        scanData.setPatient(patient);
        scanData.setExam(exam);

        // 2. AP Spine (L1-L4)
        LumbarSpineData spine = scanData.getLumbarSpine();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.788, -2.4, -0.7));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.874, -2.1, -0.4));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.931, -2.2, -0.7));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.845, -2.8, -1.5));
        spine.setCombinationScore(SpineCombination.L1_L4, BoneScore.of("L1-L4", 0.861, -2.4, -0.7));

        // 3. Left Femur
        FemurData femur = scanData.getFemur();
        femur.setLaterality("Left");
        femur.setNeck(BoneScore.of("Neck", 0.636, -2.5, -1.3));
        femur.setTotal(BoneScore.of("Total", 0.694, -2.3, -1.2));
        femur.setWards(BoneScore.of("Wards", 0.523, -2.3, -0.7));
        femur.setTroch(BoneScore.of("Troch", 0.520, -2.0, -1.2));
        femur.setShaft(BoneScore.of("Shaft", 0.862, null, null));

        // Interpret without previous Denosumab record
        OverallDxaDiagnosis diag = engine.interpret(scanData, null, null, null, LocalDate.of(2026, 11, 16));

        // Verifications:
        // 1. Lumbar selection: L1-L4 (T -2.4)
        assertThat(diag.getLumbarEvaluation().isSpineUsable()).isTrue();
        assertThat(diag.getLumbarEvaluation().getSelectedCombination()).isEqualTo(SpineCombination.L1_L4);
        assertThat(diag.getLumbarEvaluation().getSelectedScore().getTScore()).isEqualTo(-2.4);

        // 2. Femur selection: Neck (T -2.5) because Neck (-2.5) <= Total (-2.3)
        assertThat(diag.getFemurEvaluation().getSelectedRegion()).isEqualTo("Neck");
        assertThat(diag.getFemurEvaluation().getSelectedScore().getTScore()).isEqualTo(-2.5);

        // 3. Lowest between Spine (-2.4) and Femur (-2.5) is Femur Neck (-2.5)
        assertThat(diag.getWorstRegion()).isEqualTo("Femur Neck");
        assertThat(diag.getWorstTScore()).isEqualTo(-2.5);
        assertThat(diag.getWorstBmd()).isEqualTo(0.636);

        // 4. WHO Classification & HIRA reimbursement
        assertThat(diag.getWhoClassification()).isEqualTo(WhoClassification.OSTEOPOROSIS);
        assertThat(diag.isHiraReimbursementEligible()).isTrue();

        // 5. Formatted Draft Report check
        String report = diag.getDraftReportText();
        assertThat(report)
                .contains("환자A")
                .contains("지디스내과")
                .contains("L1-L4")
                .contains("Femur Neck")
                .contains("골다공증 (Osteoporosis)")
                .contains("보험 급여 인정 (T-score ≤ -2.5)");
    }

    @Test
    @DisplayName("Spine exclusion and clinical history inputs automatically update the draft report text")
    void testAutomaticReportUpdateOnClinicalAndSpineInputs() {
        DxaScanData scanData = new DxaScanData();
        PatientInfo patient = new PatientInfo("123456-1234567", "김환자", LocalDate.of(1965, 5, 20), 61.5, "Female", 155.0, 52.0, "Asian");
        patient.setPostmenopausal(true);
        patient.setFractureHistory(true);
        patient.setKidneyStone(true);
        patient.setOnHrt(true);
        patient.setBilateralOophorectomy(true);
        scanData.setPatient(patient);
        scanData.setExam(new DxaExamInfo(LocalDate.of(2026, 12, 1), "Lunar DPX", "GE Healthcare", "본원내과"));

        LumbarSpineData spine = scanData.getLumbarSpine();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.780, -2.6, -1.0));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.860, -2.1, -0.5));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 0.910, -2.0, -0.4));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.890, -2.2, -0.6));

        FemurData femur = scanData.getFemur();
        femur.setNeck(BoneScore.of("Neck", 0.650, -2.4, -1.1));
        femur.setTotal(BoneScore.of("Total", 0.700, -2.2, -0.9));

        java.util.List<LumbarClinicalFlag> flags = java.util.List.of(
                new LumbarClinicalFlag(SpineVertebra.L1, LumbarExclusionReason.DEGENERATIVE_CHANGE, "L1 압박/퇴행성 골극", true)
        );

        DenosumabAdministrationRecord lastDose = new DenosumabAdministrationRecord("123456-1234567", LocalDate.of(2026, 6, 1), -2.6);

        OverallDxaDiagnosis diag = engine.interpret(scanData, flags, lastDose, LocalDate.of(2025, 12, 1), LocalDate.of(2026, 12, 1));
        String report = diag.getDraftReportText();

        // Check that clinical history is automatically output in the draft report
        assertThat(report).contains("[임상 정보 및 위험 요인]");
        assertThat(report).contains("폐경 상태: 폐경 후 (Postmenopausal)");
        assertThat(report).contains("양측 난소 적출(BSO): 있음");
        assertThat(report).contains("골절 기왕력: 있음");
        assertThat(report).contains("호르몬 대체요법(HRT): 복용 중");
        assertThat(report).contains("신장결석 병력: 있음");

        // Check that spine exclusion with reason is automatically output
        assertThat(report).contains("- L1   : BMD 0.780  g/cm²  |  T-score -2.6   |  Z-score -1.0  [배제: L1 압박/퇴행성 골극]");

        // Check that denosumab administration history is automatically output
        assertThat(report).contains("[4. 데노수맙(프롤리아) 및 추적검사 주기 점검]");
        assertThat(report).contains("직전 투여일: 2026-06-01");
        assertThat(report).contains("차기 투여 권고일 (180일 주기): 2026-11-28");
    }

    @Test
    @DisplayName("Male patient report omits menopause verification and indicates male criteria")
    void testMalePatientInterpretationReport() {
        DxaScanData scanData = new DxaScanData();
        PatientInfo patient = new PatientInfo("700101-1234567", "박남성", LocalDate.of(1955, 3, 10), 71.0, "Male", 170.0, 68.0, "Asian");
        scanData.setPatient(patient);
        scanData.setExam(new DxaExamInfo(LocalDate.of(2026, 12, 1), "Lunar DPX", "GE Healthcare", "남성검사실"));

        LumbarSpineData spine = scanData.getLumbarSpine();
        spine.setVertebraScore(SpineVertebra.L1, BoneScore.of("L1", 0.950, -1.8, -0.2));
        spine.setVertebraScore(SpineVertebra.L2, BoneScore.of("L2", 0.980, -1.5, 0.1));
        spine.setVertebraScore(SpineVertebra.L3, BoneScore.of("L3", 1.010, -1.3, 0.3));
        spine.setVertebraScore(SpineVertebra.L4, BoneScore.of("L4", 0.990, -1.4, 0.2));

        FemurData femur = scanData.getFemur();
        femur.setNeck(BoneScore.of("Neck", 0.720, -2.6, -1.0));
        femur.setTotal(BoneScore.of("Total", 0.810, -2.0, -0.5));

        OverallDxaDiagnosis diag = engine.interpret(scanData, null, null, null, LocalDate.of(2026, 12, 1));
        String report = diag.getDraftReportText();

        assertThat(report).contains("성별 구분: 남성 (폐경 해당 없음");
        assertThat(report).doesNotContain("폐경 상태: 미입력");
        assertThat(report).contains("WHO 진단 분류  : 골다공증 (Osteoporosis)");
        assertThat(report).contains("보험 급여 인정 (T-score ≤ -2.5)");
    }
}
