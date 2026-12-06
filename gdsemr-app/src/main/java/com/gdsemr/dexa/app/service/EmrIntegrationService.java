package com.gdsemr.dexa.app.service;

import com.gdsemr.dexa.core.contract.DxaParsingContract;
import com.gdsemr.dexa.core.contract.DxaStorageContract;
import com.gdsemr.dexa.core.model.*;
import com.gdsemr.dexa.core.rules.DxaInterpretationEngine;
import com.gdsemr.dexa.parser.LunarDpxDicomParser;
import com.gdsemr.dexa.storage.DatabaseManager;
import com.gdsemr.dexa.storage.SqliteDxaStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Service bridging DEXA parsing, clinical rule interpretation, and EMR persistence.
 */
public class EmrIntegrationService {

    private static final Logger logger = LoggerFactory.getLogger(EmrIntegrationService.class);

    private final DxaParsingContract parser;
    private final DxaStorageContract storage;
    private final DxaInterpretationEngine interpretationEngine;

    public EmrIntegrationService() {
        this(new LunarDpxDicomParser(), new SqliteDxaStorageService(new DatabaseManager()), new DxaInterpretationEngine());
    }

    public EmrIntegrationService(DxaParsingContract parser, DxaStorageContract storage, DxaInterpretationEngine interpretationEngine) {
        this.parser = parser;
        this.storage = storage;
        this.interpretationEngine = interpretationEngine;
    }

    public void init() throws Exception {
        storage.initializeDatabase();
    }

    /**
     * Parses a DEXA DICOM report file into DxaScanData.
     */
    public DxaScanData loadAndParseDicom(File dicomFile) throws Exception {
        logger.info("Parsing DEXA report: {}", dicomFile.getAbsolutePath());
        return parser.parse(dicomFile);
    }

    /**
     * Executes clinical interpretation with optional lumbar exclusion flags and Denosumab history.
     */
    public OverallDxaDiagnosis interpret(DxaScanData scanData,
                                         List<LumbarClinicalFlag> clinicalFlags,
                                         DenosumabAdministrationRecord lastRecord,
                                         LocalDate evaluationDate) throws Exception {
        LocalDate priorDxaDate = null;
        if (scanData.getPatient() != null && scanData.getPatient().getPatientId() != null) {
            Optional<LocalDate> latestInDb = storage.findLatestDxaExamDate(scanData.getPatient().getPatientId());
            if (latestInDb.isPresent()) {
                priorDxaDate = latestInDb.get();
            }
        }

        return interpretationEngine.interpret(scanData, clinicalFlags, lastRecord, priorDxaDate, evaluationDate);
    }

    /**
     * Persists exam, patient, scores, and finalized interpretation to EMR storage.
     */
    public long saveToEmr(DxaScanData scanData, OverallDxaDiagnosis diagnosis) throws Exception {
        String patientId = scanData.getPatient().getPatientId();
        if (patientId == null || patientId.isBlank()) {
            throw new IllegalArgumentException("Patient ID is required for EMR persistence");
        }
        logger.info("Saving DEXA exam to EMR for patient ID: {}", patientId);
        return storage.saveExam(patientId, scanData, diagnosis);
    }

    /**
     * Retrieves Denosumab injection history for a patient.
     */
    public List<DenosumabAdministrationRecord> getDenosumabHistory(String patientId) throws Exception {
        return storage.findDenosumabRecordsByPatient(patientId);
    }

    /**
     * Records a new Denosumab injection into EMR.
     */
    public void recordDenosumabInjection(String patientId, LocalDate date, Double baselineTScore, String notes) throws Exception {
        if (storage.findPatientById(patientId).isEmpty()) {
            storage.savePatient(new PatientInfo(patientId, "환자-" + patientId, null, null, null, null, null, null));
        }
        DenosumabAdministrationRecord record = new DenosumabAdministrationRecord(patientId, date, baselineTScore);
        record.setNotes(notes);
        storage.saveDenosumabRecord(record);
    }

    /**
     * Finds saved diagnosis by exam ID.
     */
    public Optional<OverallDxaDiagnosis> getSavedDiagnosis(long examId) throws Exception {
        return storage.findDiagnosisByExamId(examId);
    }

    /**
     * Finds patient info by patient ID.
     */
    public Optional<PatientInfo> getPatient(String patientId) throws Exception {
        return storage.findPatientById(patientId);
    }
}
