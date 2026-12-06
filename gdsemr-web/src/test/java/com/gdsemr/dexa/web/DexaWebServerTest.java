package com.gdsemr.dexa.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.gdsemr.dexa.core.model.*;
import com.gdsemr.dexa.storage.DatabaseManager;
import com.gdsemr.dexa.storage.SqliteDxaStorageService;
import com.gdsemr.dexa.web.dto.InterpretRequest;
import com.gdsemr.dexa.web.dto.SaveEmrRequest;
import com.gdsemr.dexa.web.service.DexaWebService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DexaWebServerTest {

    private DexaWebServer server;
    private File tempDb;
    private DatabaseManager dbManager;
    private HttpClient client;
    private ObjectMapper objectMapper;
    private String baseUrl;

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("web_test_", ".db");
        tempDb.deleteOnExit();

        dbManager = new DatabaseManager("jdbc:sqlite:" + tempDb.getAbsolutePath());
        SqliteDxaStorageService storageService = new SqliteDxaStorageService(dbManager);
        DexaWebService webService = new DexaWebService(
                new com.gdsemr.dexa.parser.LunarDpxDicomParser(),
                storageService,
                new com.gdsemr.dexa.core.rules.DxaInterpretationEngine()
        );

        server = new DexaWebServer(webService);
        server.start(0); // Ephemeral port
        baseUrl = "http://localhost:" + server.port();

        client = HttpClient.newHttpClient();
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (server != null) {
            server.stop();
        }
        if (dbManager != null) {
            dbManager.close();
        }
        if (tempDb != null && tempDb.exists()) {
            tempDb.delete();
        }
    }

    @Test
    @DisplayName("GET / serves index.html single-page application")
    void testServeSpaIndex() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/index.html"))
                .GET()
                .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());

        assertThat(resp.statusCode()).isEqualTo(200);
        assertThat(resp.body()).contains("GDSEMR-DEXA-2026");
        assertThat(resp.body()).contains("공고 제2025-132호");
        assertThat(resp.body()).contains("btnNewPatient");
        assertThat(resp.body()).contains("New Patient");
    }

    @Test
    @DisplayName("GET /api/dexa/health returns UP status and active standards")
    void testHealthEndpoint() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/dexa/health"))
                .GET()
                .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());

        assertThat(resp.statusCode()).isEqualTo(200);
        assertThat(resp.body()).contains("\"status\":\"UP\"");
        assertThat(resp.body()).contains("HIRA Notice 2025-132");
    }

    @Test
    @DisplayName("GET /api/dexa/criteria returns bilingual text with tables")
    void testCriteriaEndpoint() throws Exception {
        // Korean
        HttpRequest koReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/dexa/criteria?lang=ko"))
                .GET()
                .build();
        HttpResponse<String> koResp = client.send(koReq, HttpResponse.BodyHandlers.ofString());
        assertThat(koResp.statusCode()).isEqualTo(200);
        assertThat(koResp.body()).contains("공고 제2025-132호");
        assertThat(koResp.body()).contains("SCORE-SEL-01");

        // English
        HttpRequest enReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/dexa/criteria?lang=en"))
                .GET()
                .build();
        HttpResponse<String> enResp = client.send(enReq, HttpResponse.BodyHandlers.ofString());
        assertThat(enResp.statusCode()).isEqualTo(200);
        assertThat(enResp.body()).contains("Notice No. 2025-132");
        assertThat(enResp.body()).contains("SCORE-SEL-01");
    }

    @Test
    @DisplayName("GET /btm/osteoporosis-treatment-options.md and .docx serve clinical reference files")
    void testTreatmentOptionsStaticServing() throws Exception {
        HttpRequest mdReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/btm/osteoporosis-treatment-options.md"))
                .GET()
                .build();
        HttpResponse<String> mdResp = client.send(mdReq, HttpResponse.BodyHandlers.ofString());
        assertThat(mdResp.statusCode()).isEqualTo(200);
        assertThat(mdResp.body()).contains("골다공증 치료 옵션 요약", "위험도 분류가 약제 선택을 결정", "순차 치료 (Sequencing)");

        HttpRequest docxReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/btm/osteoporosis-treatment-options.docx"))
                .GET()
                .build();
        HttpResponse<byte[]> docxResp = client.send(docxReq, HttpResponse.BodyHandlers.ofByteArray());
        assertThat(docxResp.statusCode()).isEqualTo(200);
        assertThat(docxResp.body().length).isGreaterThan(10000);
    }

    @Test
    @DisplayName("GET /dxa-indications-checklist.md serves screening & reimbursement checklist")
    void testIndicationsChecklistStaticServing() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/dxa-indications-checklist.md"))
                .GET()
                .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).isEqualTo(200);
        assertThat(resp.body()).contains(
                "골밀도검사(DXA) 적응증 — 체크리스트",
                "임상 적응증 (ISCD 2023)",
                "골 소실 관련 질환·약물",
                "국내 급여 대상",
                "급여 횟수·간격"
        );
    }

    @Test
    @DisplayName("POST /api/dexa/interpret performs real-time HIRA 2025-132 evaluation")
    void testInterpretEndpoint() throws Exception {
        DxaScanData scanData = createSampleScanData();

        List<LumbarClinicalFlag> flags = List.of(
                new LumbarClinicalFlag(SpineVertebra.L4, LumbarExclusionReason.COMPRESSION_FRACTURE, "L4 압박골절 소견", true)
        );

        InterpretRequest request = new InterpretRequest(scanData, flags, null, null, LocalDate.now());
        String json = objectMapper.writeValueAsString(request);

        HttpRequest postReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/dexa/interpret"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        HttpResponse<String> postResp = client.send(postReq, HttpResponse.BodyHandlers.ofString());

        assertThat(postResp.statusCode()).isEqualTo(200);
        OverallDxaDiagnosis diag = objectMapper.readValue(postResp.body(), OverallDxaDiagnosis.class);

        assertThat(diag.getLumbarEvaluation().isSpineUsable()).isTrue();
        assertThat(diag.getLumbarEvaluation().getEvaluatedScope()).isEqualTo("L1-L3");
        assertThat(diag.getLumbarEvaluation().getMeanTScore()).isEqualTo(-2.2);
        assertThat(diag.getLumbarEvaluation().getReferenceCompositeScore()).isNotNull();
        assertThat(diag.getLumbarEvaluation().getReferenceCompositeScore().getTScore()).isEqualTo(-2.2);
        assertThat(diag.getDraftReportText()).contains("요추 심사 평가치 (L1-L3): BMD 0.864 g/cm², T-score -2.2");
    }

    @Test
    @DisplayName("POST /api/dexa/save persists exam, scores, and diagnosis to SQLite")
    void testSaveEndpoint() throws Exception {
        DxaScanData scanData = createSampleScanData();
        OverallDxaDiagnosis diagnosis = new OverallDxaDiagnosis();
        diagnosis.setWorstRegion("Femur Neck");
        diagnosis.setWorstTScore(-2.5);
        diagnosis.setWorstBmd(0.636);
        diagnosis.setWhoClassification(WhoClassification.OSTEOPOROSIS);
        diagnosis.setHiraReimbursementEligible(true);
        diagnosis.setDraftReportText("소견서 테스트");

        LumbarEvaluationResult lumbar = new LumbarEvaluationResult();
        lumbar.setSpineUsable(true);
        lumbar.setSelectedCombination(SpineCombination.L1_L4);
        lumbar.setSelectedScore(BoneScore.of("L1-L4", 0.861, -2.4, -0.7));
        diagnosis.setLumbarEvaluation(lumbar);

        FemurEvaluationResult femur = new FemurEvaluationResult();
        femur.setSelectedRegion("Neck");
        femur.setSelectedScore(BoneScore.of("Neck", 0.636, -2.5, -1.1));
        diagnosis.setFemurEvaluation(femur);

        SaveEmrRequest request = new SaveEmrRequest(scanData, diagnosis);
        String json = objectMapper.writeValueAsString(request);

        HttpRequest postReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/dexa/save"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        HttpResponse<String> postResp = client.send(postReq, HttpResponse.BodyHandlers.ofString());

        assertThat(postResp.statusCode()).isEqualTo(200);
        assertThat(postResp.body()).contains("\"success\":true");
        assertThat(postResp.body()).contains("검사 ID");
    }

    private DxaScanData createSampleScanData() {
        DxaScanData scanData = new DxaScanData();

        PatientInfo patient = new PatientInfo();
        patient.setPatientId("PT-WEB01");
        patient.setName("홍길동");
        patient.setAgeYears(68.0);
        patient.setSex("F");
        patient.setPostmenopausal(true);
        patient.setHeightCm(158.0);
        patient.setWeightKg(54.0);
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
        spine.setCombinationScore(SpineCombination.L1_L4, BoneScore.of("L1-L4", 0.861, -2.4, -0.7));
        spine.setCombinationScore(SpineCombination.L1_L3, BoneScore.of("L1-L3", 0.864, -2.2, -0.6));
        scanData.setLumbarSpine(spine);

        FemurData femur = new FemurData();
        femur.setNeck(BoneScore.of("Neck", 0.636, -2.5, -1.1));
        femur.setTotal(BoneScore.of("Total", 0.694, -2.3, -0.9));
        scanData.setFemur(femur);

        return scanData;
    }
}
