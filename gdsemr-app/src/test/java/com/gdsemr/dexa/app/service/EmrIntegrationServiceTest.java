package com.gdsemr.dexa.app.service;

import com.gdsemr.dexa.core.model.*;
import com.gdsemr.dexa.core.rules.DxaInterpretationEngine;
import com.gdsemr.dexa.parser.LunarDpxDicomParser;
import com.gdsemr.dexa.parser.SyntheticLunarReport;
import com.gdsemr.dexa.storage.DatabaseManager;
import com.gdsemr.dexa.storage.SqliteDxaStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end: synthetic DICOM (no patient data) → parser → rule engine → SQLite.
 * Synthetic patient: man, 72 years, L1-L4 T = -1.9/-2.6/-2.1/-1.8, Neck T -2.7, Total T -2.2.
 */
class EmrIntegrationServiceTest {

    private static final String PATIENT_ID = SyntheticLunarReport.PATIENT_ID;
    private static final LocalDate EVALUATION_DATE = LocalDate.of(2026, 11, 16);

    private EmrIntegrationService emrService;
    private DatabaseManager dbManager;
    private File tempDb;
    private File report;

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("emr_test_", ".db");
        tempDb.deleteOnExit();
        dbManager = new DatabaseManager("jdbc:sqlite:" + tempDb.getAbsolutePath());
        SqliteDxaStorageService storageService = new SqliteDxaStorageService(dbManager);
        emrService = new EmrIntegrationService(new LunarDpxDicomParser(), storageService, new DxaInterpretationEngine());
        emrService.init();
        report = SyntheticLunarReport.standard().writeTemp();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (dbManager != null) dbManager.close();
        if (tempDb != null && tempDb.exists()) tempDb.delete();
        if (report != null) report.delete();
    }

    @Test
    @DisplayName("Full workflow: parse synthetic DICOM, interpret, save to EMR, read back")
    void testEndToEndEmrWorkflow() throws Exception {
        DxaScanData scanData = emrService.loadAndParseDicom(report);
        assertThat(scanData.getPatient().getName()).isEqualTo(SyntheticLunarReport.PATIENT_NAME);

        OverallDxaDiagnosis diagnosis = emrService.interpret(scanData, null, null, EVALUATION_DATE);
        // Lumbar HIRA mean of L1-L4 is -2.1; femur Neck -2.7 is lower than Total -2.2 and the spine.
        assertThat(diagnosis.getLumbarEvaluation().getSelectedScore().getTScore()).isEqualTo(-2.1);
        assertThat(diagnosis.getWorstRegion()).isEqualTo("Femur Neck");
        assertThat(diagnosis.getWorstTScore()).isEqualTo(-2.7);
        assertThat(diagnosis.getWhoClassification()).isEqualTo(WhoClassification.OSTEOPOROSIS);
        assertThat(diagnosis.isHiraReimbursementEligible()).isTrue();

        long examId = emrService.saveToEmr(scanData, diagnosis);
        assertThat(examId).isPositive();

        Optional<PatientInfo> patient = emrService.getPatient(PATIENT_ID);
        assertThat(patient).isPresent();
        assertThat(patient.get().getName()).isEqualTo(SyntheticLunarReport.PATIENT_NAME);

        Optional<OverallDxaDiagnosis> savedDiag = emrService.getSavedDiagnosis(examId);
        assertThat(savedDiag).isPresent();
        assertThat(savedDiag.get().getWorstTScore()).isEqualTo(-2.7);
        assertThat(savedDiag.get().getDraftReportText())
                .contains(SyntheticLunarReport.PATIENT_NAME)
                .contains("골다공증 (Osteoporosis)");
    }

    @Test
    @DisplayName("Excluding L4 (fracture) re-evaluates the lumbar spine as L1-L3 and updates the draft report")
    void testDynamicLumbarExclusion() throws Exception {
        DxaScanData scanData = emrService.loadAndParseDicom(report);

        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L4, LumbarExclusionReason.COMPRESSION_FRACTURE, "L4 압박 골절", true));
        OverallDxaDiagnosis diagnosis = emrService.interpret(scanData, flags, null, EVALUATION_DATE);

        LumbarEvaluationResult lumbar = diagnosis.getLumbarEvaluation();
        assertThat(lumbar.getExcludedVertebrae()).containsExactly(SpineVertebra.L4);
        assertThat(lumbar.getSelectedCombination()).isEqualTo(SpineCombination.L1_L3);
        assertThat(lumbar.getSelectedScore().getTScore()).isEqualTo(-2.2); // mean of -1.9, -2.6, -2.1
        assertThat(lumbar.getReferenceCompositeScore().getBmd()).isEqualTo(0.900); // device L1-L3 row

        assertThat(diagnosis.getWorstRegion()).isEqualTo("Femur Neck");
        assertThat(diagnosis.getDraftReportText())
                .contains("요추 심사 평가치 (L1-L3)")
                .contains("[배제: L4 압박 골절]");
    }

    @Test
    @DisplayName("Denosumab history: dose 190 days earlier is eligible and shows the next date")
    void testDenosumabTracking() throws Exception {
        LocalDate priorDose = LocalDate.of(2026, 5, 10);
        emrService.recordDenosumabInjection(PATIENT_ID, priorDose, -2.7, "1차 투여 완료");

        List<DenosumabAdministrationRecord> history = emrService.getDenosumabHistory(PATIENT_ID);
        assertThat(history).hasSize(1);
        assertThat(history.get(0).getAdministrationDate()).isEqualTo(priorDose);

        DxaScanData scanData = emrService.loadAndParseDicom(report);
        OverallDxaDiagnosis diagnosis = emrService.interpret(scanData, null, history.get(0), EVALUATION_DATE);

        DenosumabEvaluationResult denosumab = diagnosis.getDenosumabEvaluation();
        assertThat(denosumab.isEligibleForAdministration()).isTrue();
        assertThat(denosumab.isEarlyAdministrationRisk()).isFalse();
        assertThat(denosumab.getNextEligibleAdministrationDate()).isEqualTo(priorDose.plusDays(180));
        assertThat(diagnosis.getDraftReportText()).contains("차기 투여 권고일");
    }
}
