package com.gdsemr.dexa.app.ui;

import com.gdsemr.dexa.app.service.EmrIntegrationService;
import com.gdsemr.dexa.core.model.*;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.nio.file.StandardCopyOption;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Main JavaFX View for GDSEMR-DEXA-2026.
 */
public class DexaMainView extends BorderPane {

    private final EmrIntegrationService emrService;
    private final Stage stage;

    // Data State
    private DxaScanData currentScanData;
    private OverallDxaDiagnosis currentDiagnosis;
    private final Map<SpineVertebra, CheckBox> spineExcludeBoxes = new EnumMap<>(SpineVertebra.class);
    private final Map<SpineVertebra, ComboBox<LumbarExclusionReason>> spineReasonCombos = new EnumMap<>(SpineVertebra.class);

    // Header UI
    private Label patientNameLabel;
    private Label patientIdLabel;
    private Label patientMetaLabel;
    private Label examMetaLabel;
    private Label statusLabel;

    // Spine UI
    private VBox spineRowsBox;
    private Label spineResultSummaryLabel;
    private Label spineAuditAlertLabel;

    // Femur UI
    private VBox femurRowsBox;
    private Label femurResultSummaryLabel;

    // Denosumab UI
    private DatePicker lastDenosumabDatePicker;
    private CheckBox menopauseBox;
    private CheckBox fractureBox;
    private CheckBox kidneyStoneBox;
    private CheckBox tahBox;
    private CheckBox hrtBox;
    private CheckBox oophorectomyBox;
    private boolean showWarningOnNextInterpret;
    private Label denosumabStatusLabel;
    private Label dxaFollowUpStatusLabel;

    // Report & Summary UI
    private Label worstRegionLabel;
    private Label worstTScoreLabel;
    private Label whoDiagnosisBadge;
    private Label reimbursementBadge;
    private TextArea reportTextArea;

    public DexaMainView(Stage stage, EmrIntegrationService emrService) {
        this.stage = stage;
        this.emrService = emrService;

        setPadding(new Insets(10));
        getStyleClass().add("app-shell");
        setTop(createTopHeader());
        setCenter(createMainContent());
        setBottom(createBottomStatusBar());

        // Preload default DICOM sample if available
        File defaultFile = sampleFile("dicom003_001.dcm");
        if (defaultFile != null && defaultFile.exists()) {
            Platform.runLater(() -> loadFile(defaultFile));
        }
    }

    private Node createTopHeader() {
        VBox headerBox = new VBox(8);
        headerBox.setPadding(new Insets(5, 5, 12, 5));
        headerBox.getStyleClass().add("app-header");

        // Action Toolbar
        HBox toolBar = new HBox(10);
        toolBar.setAlignment(Pos.CENTER_LEFT);

        Label title = new Label("GDSEMR-DEXA-2026");
        title.getStyleClass().add("app-title");

        Label subtitle = new Label("DEXA 판독 및 급여 적정성 검증");
        subtitle.getStyleClass().add("app-subtitle");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button newPatientBtn = new Button("👤 New Patient");
        newPatientBtn.setOnAction(e -> handleNewPatient());

        Button criteriaBtn = new Button("📖 판독기준");
        criteriaBtn.setOnAction(e -> handleOpenDiagnosticCriteria());

        Button indicationsBtn = new Button("📋 DXA 적응증");
        indicationsBtn.setOnAction(e -> handleOpenDxaIndications());

        Button treatmentBtn = new Button("💊 치료 옵션");
        treatmentBtn.setOnAction(e -> handleOpenTreatmentOptions());

        Button openPdfBtn = new Button("📂 DICOM 검사지 선택");
        openPdfBtn.setOnAction(e -> handleOpenFile());

        Button reloadYayBtn = new Button("⚡ 샘플 DICOM 다시 불러오기");
        reloadYayBtn.setOnAction(e -> {
            File sample = sampleFile("dicom003_001.dcm");
            if (sample != null && sample.exists()) loadFile(sample);
        });

        Button copyReportBtn = new Button("📋 소견서 클립보드 복사");
        copyReportBtn.getStyleClass().add("primary-action");
        copyReportBtn.setOnAction(e -> copyReportToClipboard());

        Button saveEmrBtn = new Button("💾 EMR 저장");
        saveEmrBtn.getStyleClass().add("save-action");
        saveEmrBtn.setOnAction(e -> handleSaveToEmr());

        toolBar.getChildren().addAll(title, subtitle, spacer, newPatientBtn, criteriaBtn, indicationsBtn, treatmentBtn, openPdfBtn, reloadYayBtn, copyReportBtn, saveEmrBtn);

        // Patient / Exam Banner
        HBox banner = new HBox(20);
        banner.getStyleClass().add("patient-banner");
        banner.setAlignment(Pos.CENTER_LEFT);

        patientNameLabel = new Label("환자명: -");
        patientNameLabel.setStyle("-fx-font-weight: bold; -fx-font-size: 14px;");

        patientIdLabel = new Label("등록번호: -");
        patientMetaLabel = new Label("성별/연령/신체: -");
        examMetaLabel = new Label("검사일자/장비: -");

        banner.getChildren().addAll(patientNameLabel, patientIdLabel, patientMetaLabel, examMetaLabel);

        headerBox.getChildren().addAll(toolBar, banner);
        return headerBox;
    }

    private Node createMainContent() {
        SplitPane splitPane = new SplitPane();
        splitPane.setDividerPositions(0.52);

        // Left: Measurements, Exclusion controls, and Denosumab tracker
        VBox leftPanel = new VBox(12);
        leftPanel.setPadding(new Insets(10));
        leftPanel.getStyleClass().add("content-panel");

        leftPanel.getChildren().addAll(
                createPatientHistorySection(),
                createSpineSection(),
                createFemurSection(),
                createDenosumabSection()
        );

        ScrollPane leftScroll = new ScrollPane(leftPanel);
        leftScroll.setFitToWidth(true);

        // Right: Diagnosis, WHO classification, and EMR draft report
        VBox rightPanel = new VBox(12);
        rightPanel.setPadding(new Insets(10));
        rightPanel.getStyleClass().add("content-panel");
        rightPanel.getChildren().addAll(
                createDiagnosisSummarySection(),
                createReportDraftSection()
        );

        splitPane.getItems().addAll(leftScroll, rightPanel);
        return splitPane;
    }

    private Node createSpineSection() {
        VBox box = new VBox(6);
        box.getStyleClass().add("section-card");

        HBox titleBox = new HBox(8);
        titleBox.setAlignment(Pos.CENTER_LEFT);
        Label title = new Label("1. 요추 (AP Spine L1-L4) 측정치 및 분절 배제 관리");
        title.getStyleClass().add("section-title");
        titleBox.getChildren().add(title);

        spineRowsBox = new VBox(6);

        for (SpineVertebra v : SpineVertebra.allLevels()) {
            HBox row = new HBox(10);
            row.setAlignment(Pos.CENTER_LEFT);

            Label name = new Label(v.getLabel());
            name.setPrefWidth(35);
            name.setStyle("-fx-font-weight: bold;");

            Label valuesLabel = new Label("BMD: - | T: - | Z: -");
            valuesLabel.setPrefWidth(250);
            valuesLabel.setMinWidth(250);
            valuesLabel.setStyle("-fx-font-family: monospace;");

            CheckBox excludeBox = new CheckBox("배제");
            spineExcludeBoxes.put(v, excludeBox);

            ComboBox<LumbarExclusionReason> reasonCombo = new ComboBox<>();
            reasonCombo.getItems().addAll(
                    LumbarExclusionReason.T_SCORE_DISCREPANCY,
                    LumbarExclusionReason.DEGENERATIVE_CHANGE,
                    LumbarExclusionReason.COMPRESSION_FRACTURE,
                    LumbarExclusionReason.HARDWARE_ARTIFACT,
                    LumbarExclusionReason.OTHER
            );
            reasonCombo.setValue(LumbarExclusionReason.DEGENERATIVE_CHANGE);
            reasonCombo.setPrefWidth(230);
            reasonCombo.setDisable(true);
            spineReasonCombos.put(v, reasonCombo);

            excludeBox.selectedProperty().addListener((obs, oldV, newV) -> {
                reasonCombo.setDisable(!newV);
                triggerLiveReInterpretation();
            });

            reasonCombo.setOnAction(e -> triggerLiveReInterpretation());

            row.getChildren().addAll(name, valuesLabel, excludeBox, reasonCombo);
            spineRowsBox.getChildren().add(row);
        }

        spineResultSummaryLabel = new Label("요추 선택 조합: -");
        spineResultSummaryLabel.setStyle("-fx-font-weight: bold; -fx-text-fill: #2d3748;");

        spineAuditAlertLabel = new Label("심평원 심사 지침 검토 대기");
        spineAuditAlertLabel.setStyle("-fx-padding: 6; -fx-background-color: #ebf8ff; -fx-text-fill: #2b6cb0; -fx-background-radius: 4;");
        spineAuditAlertLabel.setWrapText(true);

        box.getChildren().addAll(titleBox, spineRowsBox, spineResultSummaryLabel, spineAuditAlertLabel);
        return box;
    }

    private Node createFemurSection() {
        VBox box = new VBox(6);
        box.getStyleClass().add("section-card");

        Label title = new Label("2. 대퇴골 (Femur) 측정치 및 진단 기준");
        title.getStyleClass().add("section-title");

        femurRowsBox = new VBox(4);
        Label note = new Label("※ 심평원 기준: Total 및 Neck 중 최저치 인정 (Wards/Troch 단독 측정 불가)");
        note.setStyle("-fx-font-size: 11px; -fx-text-fill: #718096;");

        femurResultSummaryLabel = new Label("대퇴골 판정 기준: -");
        femurResultSummaryLabel.setStyle("-fx-font-weight: bold; -fx-text-fill: #2d3748;");

        box.getChildren().addAll(title, femurRowsBox, note, femurResultSummaryLabel);
        return box;
    }

    private Node createPatientHistorySection() {
        VBox box = new VBox(6);
        box.getStyleClass().add("section-card");

        Label title = new Label("0. 환자 임상 정보");
        title.getStyleClass().add("section-title");

        menopauseBox = new CheckBox("폐경 여부 (체크: 폐경 있음 / 해제: 없음 / 불확정: 미입력)");
        menopauseBox.setAllowIndeterminate(true);
        menopauseBox.setIndeterminate(true);
        fractureBox = new CheckBox("골절 여부");
        kidneyStoneBox = new CheckBox("신장결석");
        tahBox = new CheckBox("TAH 수술 (자궁적출술)");
        hrtBox = new CheckBox("HRT 복용 중 (호르몬 치료)");
        oophorectomyBox = new CheckBox("양측 난소 적출");

        for (CheckBox cb : List.of(menopauseBox, fractureBox, kidneyStoneBox, tahBox, hrtBox, oophorectomyBox)) {
            cb.setOnAction(e -> triggerLiveReInterpretation());
        }

        VBox rows = new VBox(4, menopauseBox, fractureBox, kidneyStoneBox, tahBox, hrtBox, oophorectomyBox);
        box.getChildren().addAll(title, rows);
        return box;
    }

    private void applyClinicalHistory(PatientInfo patient) {
        patient.setPostmenopausal(menopauseBox.isIndeterminate() ? null : menopauseBox.isSelected());
        patient.setFractureHistory(fractureBox.isSelected());
        patient.setKidneyStone(kidneyStoneBox.isSelected());
        patient.setTahOperation(tahBox.isSelected());
        patient.setOnHrt(hrtBox.isSelected());
        patient.setBilateralOophorectomy(oophorectomyBox.isSelected());
    }

    private void resetClinicalHistoryInputs() {
        menopauseBox.setSelected(false);
        menopauseBox.setIndeterminate(true);
        menopauseBox.setDisable(false);
        menopauseBox.setText("폐경 여부 (체크: 폐경 있음 / 해제: 없음 / 불확정: 미입력)");
        fractureBox.setSelected(false);
        kidneyStoneBox.setSelected(false);
        tahBox.setSelected(false);
        tahBox.setDisable(false);
        hrtBox.setSelected(false);
        oophorectomyBox.setSelected(false);
        oophorectomyBox.setDisable(false);
    }

    private Node createDenosumabSection() {
        VBox box = new VBox(6);
        box.getStyleClass().add("section-card");

        Label title = new Label("3. 데노수맙(프롤리아) 투여 및 추적검사 주기 관리");
        title.getStyleClass().add("section-title");

        HBox inputRow = new HBox(10);
        inputRow.setAlignment(Pos.CENTER_LEFT);

        Label dateLabel = new Label("직전 투여일:");
        lastDenosumabDatePicker = new DatePicker();
        lastDenosumabDatePicker.setOnAction(e -> triggerLiveReInterpretation());
        lastDenosumabDatePicker.valueProperty().addListener((obs, oldV, newV) -> triggerLiveReInterpretation());

        Button addDoseBtn = new Button("투여 이력 등록");
        addDoseBtn.setOnAction(e -> handleAddDenosumabDose());

        Button proliaButton = new Button("프롤리아");
        proliaButton.setOnAction(e -> openProliaInLibreOffice());

        inputRow.getChildren().addAll(dateLabel, lastDenosumabDatePicker, addDoseBtn, proliaButton);

        denosumabStatusLabel = new Label("투여 주기: 미등록");
        denosumabStatusLabel.setWrapText(true);

        dxaFollowUpStatusLabel = new Label("DXA 추적검사 적정 시점: -");
        dxaFollowUpStatusLabel.setWrapText(true);

        box.getChildren().addAll(title, inputRow, denosumabStatusLabel, dxaFollowUpStatusLabel);
        return box;
    }

    private Node createDiagnosisSummarySection() {
        VBox box = new VBox(8);
        box.getStyleClass().add("section-card");

        Label title = new Label("종합 진단 및 급여 적정성 판정");
        title.getStyleClass().add("section-title");

        HBox badges = new HBox(10);
        badges.setAlignment(Pos.CENTER_LEFT);

        whoDiagnosisBadge = new Label("WHO 분류: -");
        whoDiagnosisBadge.setStyle("-fx-background-color: #e2e8f0; -fx-padding: 6 12; -fx-font-weight: bold; -fx-background-radius: 12;");

        reimbursementBadge = new Label("급여 인정 여부: -");
        reimbursementBadge.setStyle("-fx-background-color: #e2e8f0; -fx-padding: 6 12; -fx-font-weight: bold; -fx-background-radius: 12;");

        badges.getChildren().addAll(whoDiagnosisBadge, reimbursementBadge);

        HBox valuesRow = new HBox(20);
        worstRegionLabel = new Label("최저 부위: -");
        worstRegionLabel.setStyle("-fx-font-size: 13px; -fx-font-weight: bold;");

        worstTScoreLabel = new Label("최저 T-score: -");
        worstTScoreLabel.setStyle("-fx-font-size: 13px; -fx-font-weight: bold;");

        valuesRow.getChildren().addAll(worstRegionLabel, worstTScoreLabel);

        box.getChildren().addAll(title, badges, valuesRow);
        return box;
    }

    private Node createReportDraftSection() {
        VBox box = new VBox(6);
        VBox.setVgrow(box, Priority.ALWAYS);

        HBox reportHeader = new HBox(10);
        reportHeader.setAlignment(Pos.CENTER_LEFT);
        Label title = new Label("EMR 판독 소견서 초안");
        title.setStyle("-fx-font-weight: bold; -fx-font-size: 14px;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button copyBtn = new Button("소견서 복사");
        copyBtn.setOnAction(e -> copyReportToClipboard());
        reportHeader.getChildren().addAll(title, spacer, copyBtn);

        reportTextArea = new TextArea();
        reportTextArea.setStyle("-fx-font-family: 'Consolas', 'Courier New', monospace; -fx-font-size: 12px;");
        reportTextArea.setEditable(true);
        VBox.setVgrow(reportTextArea, Priority.ALWAYS);

        box.getChildren().addAll(reportHeader, reportTextArea);
        return box;
    }

    private Node createBottomStatusBar() {
        HBox statusBar = new HBox(15);
        statusBar.setPadding(new Insets(5));
        statusBar.getStyleClass().add("status-bar");
        statusBar.setAlignment(Pos.CENTER_LEFT);

        statusLabel = new Label("시스템 준비 완료.");
        statusLabel.setStyle("-fx-text-fill: #4a5568; -fx-font-size: 12px;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button referenceButton = new Button("📖 판독기준");
        referenceButton.setOnAction(e -> handleOpenDiagnosticCriteria());

        Button indicationsButton = new Button("📋 DXA 적응증");
        indicationsButton.setOnAction(e -> handleOpenDxaIndications());

        Button treatmentButton = new Button("💊 치료 옵션");
        treatmentButton.setOnAction(e -> handleOpenTreatmentOptions());

        Button followUpButton = new Button("Follow-up 추적 일정");
        followUpButton.setOnAction(e -> handleOpenFollowUp());

        Button quitButton = new Button("종료");
        quitButton.setOnAction(e -> stage.fireEvent(
                new javafx.stage.WindowEvent(stage, javafx.stage.WindowEvent.WINDOW_CLOSE_REQUEST)));

        statusBar.getChildren().addAll(statusLabel, spacer, referenceButton, indicationsButton, treatmentButton, followUpButton, quitButton);
        return statusBar;
    }

    private void handleOpenDxaIndications() {
        try (InputStream input = DexaMainView.class.getResourceAsStream("/reference/dxa-indications-checklist.txt")) {
            if (input == null) throw new IOException("DXA 적응증 체크리스트 문서를 찾을 수 없습니다.");
            TextArea viewer = new TextArea(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            viewer.setEditable(false);
            viewer.setWrapText(true);
            viewer.setPrefSize(840, 640);
            viewer.setStyle("-fx-font-family: monospace; -fx-font-size: 13px;");

            Dialog<Void> dialog = new Dialog<>();
            dialog.initOwner(stage);
            dialog.setTitle("골밀도검사(DXA) 적응증 — 체크리스트");
            dialog.setHeaderText("내분비(당뇨병·갑상선) 외래 DXA 임상·급여 적응증 체크리스트 · 급여 사유 진료기록 필수");
            dialog.getDialogPane().setContent(viewer);
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.showAndWait();
        } catch (IOException e) {
            showAlert("문서 열기 실패", "골밀도검사 적응증 체크리스트 문서를 읽을 수 없습니다.\n" + e.getMessage());
        }
    }

    private void handleOpenTreatmentOptions() {
        try (InputStream input = DexaMainView.class.getResourceAsStream("/reference/osteoporosis-treatment-options.txt")) {
            if (input == null) throw new IOException("치료 옵션 문서를 찾을 수 없습니다.");
            TextArea viewer = new TextArea(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            viewer.setEditable(false);
            viewer.setWrapText(true);
            viewer.setPrefSize(840, 640);
            viewer.setStyle("-fx-font-family: monospace; -fx-font-size: 13px;");

            Dialog<Void> dialog = new Dialog<>();
            dialog.initOwner(stage);
            dialog.setTitle("골다공증 치료 옵션 요약 (DEXA-Tx Reference)");
            dialog.setHeaderText("내분비(당뇨병·갑상선) 외래 골다공증 치료 옵션 요약 · 처방 전 최신 고시 확인 필요");
            dialog.getDialogPane().setContent(viewer);
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.showAndWait();
        } catch (IOException e) {
            showAlert("문서 열기 실패", "골다공증 치료 옵션 요약 문서를 읽을 수 없습니다.\n" + e.getMessage());
        }
    }

    private void openProliaInLibreOffice() {
        try (InputStream input = DexaMainView.class.getResourceAsStream("/reference/prolia.docx")) {
            if (input == null) throw new IOException("프롤리아 문서를 찾을 수 없습니다.");
            java.nio.file.Path copy = Files.createTempFile("gdsemr-prolia-", ".docx");
            copy.toFile().deleteOnExit();
            Files.copy(input, copy, StandardCopyOption.REPLACE_EXISTING);
            new ProcessBuilder("libreoffice", "--view", copy.toAbsolutePath().toString()).start();
            statusLabel.setText("LibreOffice에서 프롤리아 참고 문서를 열고 있습니다.");
        } catch (IOException | SecurityException e) {
            showAlert("프롤리아 문서 열기 실패", "LibreOffice를 실행할 수 없습니다. 설치 및 실행 환경을 확인하세요.\n" + e.getMessage());
        }
    }

    private void handleOpenFollowUp() {
        try (InputStream input = DexaMainView.class.getResourceAsStream("/reference/follow-up.txt")) {
            if (input == null) throw new IOException("추적 일정 문서를 찾을 수 없습니다.");
            TextArea viewer = new TextArea(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            viewer.setEditable(false);
            viewer.setWrapText(true);
            viewer.setPrefSize(760, 600);

            Dialog<Void> dialog = new Dialog<>();
            dialog.initOwner(stage);
            dialog.setTitle("Follow-up 추적 일정");
            dialog.setHeaderText("권장 추적 스케줄 · 환자별 의사 확인 필요");
            dialog.getDialogPane().setContent(viewer);
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.showAndWait();
        } catch (IOException e) {
            showAlert("문서 열기 실패", "추적 일정 문서를 읽을 수 없습니다.\n" + e.getMessage());
        }
    }

    static String loadReferenceString(String resourcePath) throws IOException {
        try (InputStream in = DexaMainView.class.getResourceAsStream(resourcePath)) {
            if (in == null) throw new IOException("리소스를 찾을 수 없습니다: " + resourcePath);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void handleOpenDiagnosticCriteria() {
        try {
            String koText = loadReferenceString("/reference/diagnostic-criteria-ko.txt");
            String enText = loadReferenceString("/reference/diagnostic-criteria-en.txt");

            TabPane tabPane = new TabPane();
            tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

            Tab koTab = new Tab("🇰🇷 한국어 판독 기준 및 알고리즘", createMonospaceViewer(koText, "diagnostic-criteria-ko.txt"));
            Tab enTab = new Tab("🇺🇸 English Diagnostic Criteria & Algorithms", createMonospaceViewer(enText, "diagnostic-criteria-en.txt"));

            tabPane.getTabs().addAll(koTab, enTab);
            tabPane.setPrefSize(1040, 700);

            Dialog<Void> dialog = new Dialog<>();
            dialog.initOwner(stage);
            dialog.setTitle("GDSEMR-DEXA-2026 : 골밀도 판독 기준 및 급여 심사 알고리즘 대장");
            dialog.setHeaderText("보건복지부/심평원 공고 제2025-132호 · ISCD 2023 Adult Positions · WHO 골밀도 판정 기준");
            dialog.getDialogPane().setContent(tabPane);
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.showAndWait();
        } catch (IOException e) {
            showAlert("판독 기준 문서 열기 실패", "판독 기준 참고 파일을 읽을 수 없습니다.\n" + e.getMessage());
        }
    }

    private Node createMonospaceViewer(String content, String defaultFileName) {
        VBox box = new VBox(8);
        box.setPadding(new Insets(10));
        box.setStyle("-fx-background-color: #f7fafc;");

        HBox actionRow = new HBox(10);
        actionRow.setAlignment(Pos.CENTER_LEFT);

        Button copyBtn = new Button("📋 전체 내용 복사");
        copyBtn.setOnAction(e -> {
            Clipboard clipboard = Clipboard.getSystemClipboard();
            ClipboardContent c = new ClipboardContent();
            c.putString(content);
            clipboard.setContent(c);
            statusLabel.setText("판독 기준 전문을 클립보드에 복사했습니다.");
        });

        Button saveBtn = new Button("💾 텍스트 파일 저장");
        saveBtn.setOnAction(e -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("판독 기준 문서 저장");
            chooser.setInitialFileName(defaultFileName);
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("텍스트 문서 (*.txt)", "*.txt"));
            File file = chooser.showSaveDialog(stage);
            if (file != null) {
                try {
                    Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
                    statusLabel.setText("판독 기준 문서를 저장했습니다: " + file.getName());
                } catch (IOException ex) {
                    showAlert("저장 실패", "파일 저장 중 오류가 발생했습니다: " + ex.getMessage());
                }
            }
        });

        Label hintLabel = new Label("※ 등폭 글꼴(Monospace)로 정렬된 표가 포함되어 있습니다.");
        hintLabel.setStyle("-fx-text-fill: #718096; -fx-font-size: 11px;");

        actionRow.getChildren().addAll(copyBtn, saveBtn, hintLabel);

        TextArea textArea = new TextArea(content);
        textArea.setEditable(false);
        textArea.setWrapText(false);
        textArea.setStyle("-fx-font-family: 'Consolas', 'Menlo', 'Courier New', monospace; -fx-font-size: 12.5px; -fx-text-fill: #1a202c; -fx-control-inner-background: #ffffff;");
        VBox.setVgrow(textArea, Priority.ALWAYS);

        box.getChildren().addAll(actionRow, textArea);
        return box;
    }

    private void handleOpenReference(String resource, String title, String header, String fileName) {
        try (InputStream input = DexaMainView.class.getResourceAsStream(resource)) {
            if (input == null) throw new IOException("참고 문서를 찾을 수 없습니다.");
            byte[] document = input.readAllBytes();
            ScrollPane viewer = createDocumentViewer(document);
            viewer.setPrefSize(1000, 650);

            Dialog<ButtonType> dialog = new Dialog<>();
            dialog.initOwner(stage);
            dialog.setTitle(title);
            dialog.setHeaderText(header);
            dialog.getDialogPane().setContent(viewer);
            ButtonType save = new ButtonType("DOCX 저장", ButtonBar.ButtonData.OTHER);
            dialog.getDialogPane().getButtonTypes().addAll(save, ButtonType.CLOSE);
            dialog.getDialogPane().lookupButton(save).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
                event.consume();
                FileChooser chooser = new FileChooser();
                chooser.setTitle(title + " 저장");
                chooser.setInitialFileName(fileName);
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Word 문서 (*.docx)", "*.docx"));
                File selected = chooser.showSaveDialog(dialog.getDialogPane().getScene().getWindow());
                if (selected != null) {
                    try (InputStream copy = new ByteArrayInputStream(document)) {
                        Files.copy(copy, selected.toPath(), StandardCopyOption.REPLACE_EXISTING);
                        statusLabel.setText("참고 문서를 저장했습니다: " + selected.getName());
                    } catch (IOException | SecurityException e) {
                        showAlert("문서 저장 실패", "문서를 저장할 수 없습니다.\n" + e.getMessage());
                    }
                }
            });
            dialog.showAndWait();
        } catch (IOException | ParserConfigurationException | SAXException e) {
            showAlert("문서 열기 실패", "참고 문서를 읽을 수 없습니다.\n" + e.getMessage());
        }
    }

    private ScrollPane createDocumentViewer(byte[] document)
            throws IOException, ParserConfigurationException, SAXException {
        org.w3c.dom.Document xml = readDocumentXml(document);
        VBox content = new VBox(10);
        content.setPadding(new Insets(18));
        content.setStyle("-fx-background-color: #fffdf8;");
        NodeList children = xml.getElementsByTagNameNS(WORD_NAMESPACE, "body").item(0).getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            org.w3c.dom.Node item = children.item(i);
            if (!(item instanceof Element element) || !WORD_NAMESPACE.equals(element.getNamespaceURI())) continue;
            if ("p".equals(element.getLocalName())) {
                String text = documentText(element);
                if (!text.isBlank()) {
                    Label paragraph = new Label(text);
                    paragraph.setWrapText(true);
                    paragraph.setMaxWidth(1150);
                    content.getChildren().add(paragraph);
                }
            } else if ("tbl".equals(element.getLocalName())) {
                content.getChildren().add(createDocumentTable(element));
            }
        }
        ScrollPane scroll = new ScrollPane(content);
        scroll.setPannable(true);
        return scroll;
    }

    private GridPane createDocumentTable(Element table) {
        GridPane grid = new GridPane();
        grid.setStyle("-fx-background-color: #c8b89c; -fx-hgap: 1; -fx-vgap: 1; -fx-padding: 1;");
        int rowIndex = 0;
        for (org.w3c.dom.Node row = table.getFirstChild(); row != null; row = row.getNextSibling()) {
            if (!(row instanceof Element rowElement) || !WORD_NAMESPACE.equals(row.getNamespaceURI())
                    || !"tr".equals(row.getLocalName())) continue;
            int column = 0;
            for (org.w3c.dom.Node cell = row.getFirstChild(); cell != null; cell = cell.getNextSibling()) {
                if (!(cell instanceof Element cellElement) || !WORD_NAMESPACE.equals(cell.getNamespaceURI())
                        || !"tc".equals(cell.getLocalName())) continue;
                Label label = new Label(documentText(cellElement));
                label.setWrapText(true);
                label.setMinWidth(220);
                label.setPrefWidth(220);
                label.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
                label.setPadding(new Insets(9));
                label.setStyle(rowIndex == 0
                        ? "-fx-background-color: #e9d7b7; -fx-font-weight: bold; -fx-text-fill: #49352b;"
                        : "-fx-background-color: #fffdf8; -fx-text-fill: #342c27;");
                grid.add(label, column++, rowIndex);
            }
            rowIndex++;
        }
        return grid;
    }

    private static String documentText(Element element) {
        NodeList paragraphs = element.getElementsByTagNameNS(WORD_NAMESPACE, "p");
        if ("p".equals(element.getLocalName())) return paragraphText(element);
        StringJoiner result = new StringJoiner("\n");
        for (int i = 0; i < paragraphs.getLength(); i++) {
            String text = paragraphText((Element) paragraphs.item(i));
            if (!text.isBlank()) result.add(text);
        }
        return result.toString();
    }

    private static String paragraphText(Element paragraph) {
        NodeList texts = paragraph.getElementsByTagNameNS(WORD_NAMESPACE, "t");
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < texts.getLength(); i++) result.append(texts.item(i).getTextContent());
        return result.toString();
    }

    private static final String WORD_NAMESPACE = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";

    static org.w3c.dom.Document readDocumentXml(byte[] document)
            throws IOException, ParserConfigurationException, SAXException {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(document))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!"word/document.xml".equals(entry.getName())) continue;
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                factory.setNamespaceAware(true);
                factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
                return factory.newDocumentBuilder().parse(zip);
            }
        }
        throw new IOException("DOCX 문서 내용을 찾을 수 없습니다.");
    }

    static String readReferenceText(byte[] document) throws IOException, XMLStreamException {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(document))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!"word/document.xml".equals(entry.getName())) continue;
                XMLInputFactory factory = XMLInputFactory.newFactory();
                factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
                factory.setProperty("javax.xml.stream.isSupportingExternalEntities", false);
                XMLStreamReader reader = factory.createXMLStreamReader(zip);
                StringBuilder result = new StringBuilder();
                while (reader.hasNext()) {
                    int event = reader.next();
                    if (event == XMLStreamConstants.START_ELEMENT && "t".equals(reader.getLocalName())) {
                        result.append(reader.getElementText());
                    } else if (event == XMLStreamConstants.END_ELEMENT && "p".equals(reader.getLocalName())) {
                        result.append("\n\n");
                    }
                }
                reader.close();
                return result.toString();
            }
        }
        throw new IOException("DOCX 문서 내용을 찾을 수 없습니다.");
    }

    private static File sampleDirectory() {
        String dir = System.getenv("GDSEMR_SAMPLE_DIR");
        return dir == null || dir.isBlank() ? null : new File(dir);
    }

    private static File sampleFile(String name) {
        File dir = sampleDirectory();
        return dir == null ? null : new File(dir, name);
    }

    public void handleNewPatient() {
        this.currentScanData = null;
        this.currentDiagnosis = null;
        this.showWarningOnNextInterpret = false;

        // Reset Header Banner
        if (patientNameLabel != null) patientNameLabel.setText("환자명: -");
        if (patientIdLabel != null) patientIdLabel.setText("등록번호: -");
        if (patientMetaLabel != null) patientMetaLabel.setText("성별/연령/신체: -");
        if (examMetaLabel != null) examMetaLabel.setText("검사일자/장비: -");

        // Reset Clinical History
        resetClinicalHistoryInputs();

        // Reset Spine individual rows
        if (spineRowsBox != null) {
            for (Node node : spineRowsBox.getChildren()) {
                if (node instanceof HBox row && row.getChildren().size() > 1) {
                    if (row.getChildren().get(1) instanceof Label valLabel) {
                        valLabel.setText("BMD: - | T: - | Z: -");
                    }
                }
            }
        }
        for (SpineVertebra v : SpineVertebra.allLevels()) {
            CheckBox cb = spineExcludeBoxes.get(v);
            if (cb != null) {
                cb.setSelected(false);
            }
            ComboBox<LumbarExclusionReason> combo = spineReasonCombos.get(v);
            if (combo != null) {
                combo.setValue(LumbarExclusionReason.DEGENERATIVE_CHANGE);
                combo.setDisable(true);
            }
        }
        if (spineResultSummaryLabel != null) {
            spineResultSummaryLabel.setText("요추 선택 조합: -");
            spineResultSummaryLabel.setStyle("-fx-font-weight: bold; -fx-text-fill: #2d3748;");
        }
        if (spineAuditAlertLabel != null) {
            spineAuditAlertLabel.setText("심평원 심사 지침 검토 대기");
            spineAuditAlertLabel.setStyle("-fx-padding: 6; -fx-background-color: #ebf8ff; -fx-text-fill: #2b6cb0; -fx-background-radius: 4;");
        }

        // Reset Femur rows
        if (femurRowsBox != null) {
            femurRowsBox.getChildren().clear();
        }
        if (femurResultSummaryLabel != null) {
            femurResultSummaryLabel.setText("대퇴골 판정 기준: -");
            femurResultSummaryLabel.setStyle("-fx-font-weight: bold; -fx-text-fill: #2d3748;");
        }

        // Reset Denosumab section
        if (lastDenosumabDatePicker != null) {
            lastDenosumabDatePicker.setValue(null);
        }
        if (denosumabStatusLabel != null) {
            denosumabStatusLabel.setText("투여 주기: 미등록");
            denosumabStatusLabel.setStyle("");
        }
        if (dxaFollowUpStatusLabel != null) {
            dxaFollowUpStatusLabel.setText("DXA 추적검사 적정 시점: -");
            dxaFollowUpStatusLabel.setStyle("");
        }

        // Reset Badges & Summaries
        if (whoDiagnosisBadge != null) {
            whoDiagnosisBadge.setText("WHO 분류: -");
            whoDiagnosisBadge.setStyle("-fx-background-color: #e2e8f0; -fx-padding: 6 12; -fx-font-weight: bold; -fx-background-radius: 12;");
        }
        if (reimbursementBadge != null) {
            reimbursementBadge.setText("급여 인정 여부: -");
            reimbursementBadge.setStyle("-fx-background-color: #e2e8f0; -fx-padding: 6 12; -fx-font-weight: bold; -fx-background-radius: 12;");
        }
        if (worstRegionLabel != null) {
            worstRegionLabel.setText("최저 부위: -");
        }
        if (worstTScoreLabel != null) {
            worstTScoreLabel.setText("최저 T-score: -");
        }

        // Reset Report Area
        if (reportTextArea != null) {
            reportTextArea.clear();
        }

        // Status bar
        if (statusLabel != null) {
            statusLabel.setText("신규 환자 준비 완료. 새 DICOM 검사지를 선택하세요.");
        }
    }

    private void handleOpenFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("DEXA 검사 결과지(DICOM) 선택");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("DICOM Files (*.dcm)", "*.dcm"));
        File initial = sampleDirectory();
        if (initial != null && initial.exists()) {
            chooser.setInitialDirectory(initial);
        }
        File selected = chooser.showOpenDialog(stage);
        if (selected != null) {
            loadFile(selected);
        }
    }

    public void loadFile(File file) {
        try {
            statusLabel.setText("DICOM 파싱 중: " + file.getName() + "...");
            this.currentScanData = emrService.loadAndParseDicom(file);
            resetClinicalHistoryInputs();
            showWarningOnNextInterpret = true;
            updateViewWithScanData();
            triggerLiveReInterpretation();
            statusLabel.setText("검사지 파싱 성공: " + file.getName());
        } catch (Exception e) {
            statusLabel.setText("파싱 오류: " + e.getMessage());
            showAlert("파일 열기 실패", "DEXA DICOM을 파싱하는 중 오류가 발생했습니다: " + e.getMessage());
        }
    }

    private void updateViewWithScanData() {
        if (currentScanData == null) return;

        PatientInfo p = currentScanData.getPatient();
        DxaExamInfo e = currentScanData.getExam();

        patientNameLabel.setText("환자명: " + (p.getName() != null ? p.getName() : "-"));
        patientIdLabel.setText("등록번호: " + (p.getPatientId() != null ? p.getPatientId() : "-"));
        patientMetaLabel.setText(String.format("성별/연령/신체: %s / %.1f세 / %.1fcm, %.1fkg",
                p.getSex() != null ? p.getSex() : "-",
                p.getAgeYears() != null ? p.getAgeYears() : 0.0,
                p.getHeightCm() != null ? p.getHeightCm() : 0.0,
                p.getWeightKg() != null ? p.getWeightKg() : 0.0));
        examMetaLabel.setText(String.format("검사일자/장비: %s / %s (%s)",
                e.getExamDate() != null ? e.getExamDate().toString() : "-",
                e.getEquipmentModel() != null ? e.getEquipmentModel() : "-",
                e.getHospitalName() != null ? e.getHospitalName() : "-"));

        // Adapt clinical history controls for male patients
        String sex = p.getSex() == null ? "" : p.getSex().strip().toUpperCase();
        boolean isMale = sex.startsWith("M") || sex.equals("남") || sex.equals("남성");
        if (isMale) {
            menopauseBox.setSelected(false);
            menopauseBox.setIndeterminate(false);
            menopauseBox.setDisable(true);
            menopauseBox.setText("폐경 여부: 해당 없음 (남성)");
            tahBox.setSelected(false);
            tahBox.setDisable(true);
            oophorectomyBox.setSelected(false);
            oophorectomyBox.setDisable(true);
        } else {
            menopauseBox.setDisable(false);
            menopauseBox.setText("폐경 여부 (체크: 폐경 있음 / 해제: 없음 / 불확정: 미입력)");
            tahBox.setDisable(false);
            oophorectomyBox.setDisable(false);
        }

        // Update Spine individual rows
        LumbarSpineData spine = currentScanData.getLumbarSpine();
        int idx = 0;
        for (SpineVertebra v : SpineVertebra.allLevels()) {
            if (idx < spineRowsBox.getChildren().size()) {
                HBox row = (HBox) spineRowsBox.getChildren().get(idx);
                Label valLabel = (Label) row.getChildren().get(1);
                BoneScore score = spine.getVertebraScore(v);
                if (score != null) {
                    valLabel.setText(String.format("BMD: %.3f | T: %.1f | Z: %.1f",
                            score.getBmd() != null ? score.getBmd() : 0.0,
                            score.getTScore() != null ? score.getTScore() : 0.0,
                            score.getZScore() != null ? score.getZScore() : 0.0));
                } else {
                    valLabel.setText("측정치 없음");
                }
            }
            idx++;
        }

        // Update Femur rows
        femurRowsBox.getChildren().clear();
        FemurData femur = currentScanData.getFemur();
        addFemurRow("Neck", femur.getNeck());
        addFemurRow("Total", femur.getTotal());
        addFemurRow("Wards", femur.getWards());
        addFemurRow("Troch", femur.getTroch());
        addFemurRow("Shaft", femur.getShaft());

        // Check previous Denosumab record in DB
        try {
            if (p.getPatientId() != null) {
                List<DenosumabAdministrationRecord> list = emrService.getDenosumabHistory(p.getPatientId());
                if (!list.isEmpty()) {
                    lastDenosumabDatePicker.setValue(list.get(0).getAdministrationDate());
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void addFemurRow(String reg, BoneScore score) {
        HBox row = new HBox(15);
        row.setAlignment(Pos.CENTER_LEFT);
        Label name = new Label(String.format("%-6s", reg));
        name.setStyle("-fx-font-weight: bold; -fx-pref-width: 60;");

        Label val;
        if (score != null) {
            val = new Label(String.format("BMD: %.3f g/cm²  |  T-score: %.1f  |  Z-score: %.1f",
                    score.getBmd() != null ? score.getBmd() : 0.0,
                    score.getTScore() != null ? score.getTScore() : 0.0,
                    score.getZScore() != null ? score.getZScore() : 0.0));
            val.setStyle("-fx-font-family: monospace; -fx-font-weight: bold;");
        } else {
            val = new Label("측정치 없음");
        }
        row.getChildren().addAll(name, val);
        femurRowsBox.getChildren().add(row);
    }

    private void triggerLiveReInterpretation() {
        if (currentScanData == null) return;

        applyClinicalHistory(currentScanData.getPatient());

        List<LumbarClinicalFlag> flags = new ArrayList<>();
        for (SpineVertebra v : SpineVertebra.allLevels()) {
            CheckBox cb = spineExcludeBoxes.get(v);
            if (cb != null && cb.isSelected()) {
                ComboBox<LumbarExclusionReason> combo = spineReasonCombos.get(v);
                LumbarExclusionReason reason = combo != null ? combo.getValue() : LumbarExclusionReason.DEGENERATIVE_CHANGE;
                flags.add(new LumbarClinicalFlag(v, reason, reason.getDescription(), true));
            }
        }

        DenosumabAdministrationRecord lastRecord = null;
        if (lastDenosumabDatePicker.getValue() != null) {
            lastRecord = new DenosumabAdministrationRecord(
                    currentScanData.getPatient().getPatientId(),
                    lastDenosumabDatePicker.getValue(),
                    -2.5
            );
        }

        try {
            this.currentDiagnosis = emrService.interpret(currentScanData, flags, lastRecord, LocalDate.now());
            updateViewWithDiagnosis();
            if (showWarningOnNextInterpret) {
                showWarningOnNextInterpret = false;
                showScoreBasisWarning();
            }
        } catch (Exception e) {
            statusLabel.setText("판독 오류: " + e.getMessage());
        }
    }

    private void updateViewWithDiagnosis() {
        if (currentDiagnosis == null) return;

        LumbarEvaluationResult lumbar = currentDiagnosis.getLumbarEvaluation();
        FemurEvaluationResult femur = currentDiagnosis.getFemurEvaluation();
        DenosumabEvaluationResult denosumab = currentDiagnosis.getDenosumabEvaluation();

        // 1. Spine Summary
        if (lumbar.isSpineUsable() && lumbar.getSelectedScore() != null) {
            String scopeLabel = lumbar.getEvaluatedScope() != null ? lumbar.getEvaluatedScope()
                    : (lumbar.getSelectedCombination() != null ? lumbar.getSelectedCombination().getLabel() : "유효 분절");
            String refComp = (lumbar.getReferenceCompositeScore() != null && lumbar.getSelectedCombination() != null)
                    ? String.format(" [장비 %s: T %.1f]", lumbar.getSelectedCombination().getLabel(), lumbar.getReferenceCompositeScore().getTScore())
                    : "";
            spineResultSummaryLabel.setText(String.format("요추 심사 기준: %s 평균 (BMD %.3f, T-score %.1f)%s",
                    scopeLabel,
                    lumbar.getSelectedScore().getBmd() != null ? lumbar.getSelectedScore().getBmd() : 0.0,
                    lumbar.getSelectedScore().getTScore() != null ? lumbar.getSelectedScore().getTScore() : 0.0,
                    refComp));
            spineResultSummaryLabel.setStyle("-fx-font-weight: bold; -fx-text-fill: #276749;");
        } else {
            spineResultSummaryLabel.setText("요추 선택 조합: [청구/판정 불가 - 최소 2부위 적합 분절 미달]");
            spineResultSummaryLabel.setStyle("-fx-font-weight: bold; -fx-text-fill: #c53030;");
        }

        // Spine Warnings & Rationale
        StringBuilder spineAudit = new StringBuilder(lumbar.getAuditRationale());
        for (String w : lumbar.getWarnings()) {
            spineAudit.append("\n• ").append(w);
        }
        spineAuditAlertLabel.setText(spineAudit.toString());
        if (!lumbar.isSpineUsable() || lumbar.isCutRiskAlert()) {
            spineAuditAlertLabel.setStyle("-fx-padding: 6; -fx-background-color: #fff5f5; -fx-text-fill: #c53030; -fx-background-radius: 4; -fx-font-weight: bold;");
        } else {
            spineAuditAlertLabel.setStyle("-fx-padding: 6; -fx-background-color: #ebf8ff; -fx-text-fill: #2b6cb0; -fx-background-radius: 4;");
        }

        // 2. Femur Summary
        if (femur.getSelectedScore() != null) {
            femurResultSummaryLabel.setText(String.format("대퇴골 판정 기준: %s (BMD %.3f, T-score %.1f) - %s",
                    femur.getSelectedRegion(),
                    femur.getSelectedScore().getBmd() != null ? femur.getSelectedScore().getBmd() : 0.0,
                    femur.getSelectedScore().getTScore() != null ? femur.getSelectedScore().getTScore() : 0.0,
                    femur.getRationale() != null ? femur.getRationale() : ""));
        }

        // 3. Denosumab Status
        if (denosumab != null && denosumab.getLastAdministrationDate() != null) {
            String adminText = String.format("투여 간격: %s (%d일 경과, %s)",
                    denosumab.isEarlyAdministrationRisk() ? "⚠️ 삭감 위험 (조기 투여)" : "✅ 적정 투여 가능",
                    denosumab.getDaysSinceLastAdministration() != null ? denosumab.getDaysSinceLastAdministration() : 0,
                    denosumab.getNextEligibleAdministrationDate() != null ? "차기 적격일: " + denosumab.getNextEligibleAdministrationDate() : "");
            denosumabStatusLabel.setText(adminText);
            denosumabStatusLabel.setStyle(denosumab.isEarlyAdministrationRisk()
                    ? "-fx-text-fill: #c53030; -fx-font-weight: bold;" : "-fx-text-fill: #276749; -fx-font-weight: bold;");

            String dxaText = String.format("DXA 추적검사: %s (%s)",
                    denosumab.isEarlyDxaRisk() ? "⚠️ 조기 검사 삭감 주의" : "✅ 급여 인정 가능",
                    denosumab.getNextEligibleDxaFollowUpDate() != null ? "적정 시점: " + denosumab.getNextEligibleDxaFollowUpDate() : "");
            dxaFollowUpStatusLabel.setText(dxaText);
            dxaFollowUpStatusLabel.setStyle(denosumab.isEarlyDxaRisk()
                    ? "-fx-text-fill: #c53030;" : "-fx-text-fill: #276749;");
        } else {
            denosumabStatusLabel.setText("투여 주기: 직전 투여 이력 없음");
            denosumabStatusLabel.setStyle("-fx-text-fill: #718096;");
            dxaFollowUpStatusLabel.setText("DXA 추적검사 적정 시점: 1년(365일) 간격 권고");
            dxaFollowUpStatusLabel.setStyle("-fx-text-fill: #718096;");
        }

        // 4. Badges & Top Summary
        worstRegionLabel.setText("최저 부위: " + currentDiagnosis.getWorstRegion());
        com.gdsemr.dexa.core.rules.ScoreBasisRules.Basis basisKind = currentDiagnosis.getScoreBasis() != null
                ? currentDiagnosis.getScoreBasis().basis() : null;
        if (basisKind == com.gdsemr.dexa.core.rules.ScoreBasisRules.Basis.Z_SCORE_AGE_RANGE) {
            worstTScoreLabel.setText(String.format("판정 기준: Z-score (연령 기대 범위) - 최저 Z-score: %s",
                    currentDiagnosis.getWorstZScore() != null ? String.format("%.1f", currentDiagnosis.getWorstZScore()) : "-"));
        } else if (basisKind == com.gdsemr.dexa.core.rules.ScoreBasisRules.Basis.REVIEW_REQUIRED) {
            worstTScoreLabel.setText("판정 보류: " + currentDiagnosis.getScoreBasis().reason()
                    + " (참고 T-score " + (currentDiagnosis.getWorstTScore() != null ? String.format("%.1f", currentDiagnosis.getWorstTScore()) : "-") + ", 판정에 사용하지 않음)");
        } else {
            worstTScoreLabel.setText(String.format("판정 기준: T-score (WHO) - 최저 T-score: %.1f (BMD %.3f)",
                    currentDiagnosis.getWorstTScore() != null ? currentDiagnosis.getWorstTScore() : 0.0,
                    currentDiagnosis.getWorstBmd() != null ? currentDiagnosis.getWorstBmd() : 0.0));
        }

        WhoClassification who = currentDiagnosis.getWhoClassification();
        if (who == null) {
            whoDiagnosisBadge.setText(currentDiagnosis.getScoreBasis() != null && currentDiagnosis.getScoreBasis().basis()
                    == com.gdsemr.dexa.core.rules.ScoreBasisRules.Basis.Z_SCORE_AGE_RANGE
                    ? "WHO 분류 미적용 (Z-score 기준)" : "WHO 진단: 미산정 (의사 확인 필요)");
            whoDiagnosisBadge.setStyle("-fx-background-color: #e2e8f0; -fx-text-fill: #2d3748; -fx-padding: 6 12; -fx-font-weight: bold; -fx-background-radius: 12;");
        } else if (who == WhoClassification.OSTEOPOROSIS) {
            whoDiagnosisBadge.setText("WHO 진단: 골다공증 (Osteoporosis)");
            whoDiagnosisBadge.setStyle("-fx-background-color: #feb2b2; -fx-text-fill: #9b2c2c; -fx-padding: 6 12; -fx-font-weight: bold; -fx-background-radius: 12;");
        } else if (who == WhoClassification.OSTEOPENIA) {
            whoDiagnosisBadge.setText("WHO 진단: 골감소증 (Osteopenia)");
            whoDiagnosisBadge.setStyle("-fx-background-color: #feebc8; -fx-text-fill: #7b341e; -fx-padding: 6 12; -fx-font-weight: bold; -fx-background-radius: 12;");
        } else {
            whoDiagnosisBadge.setText("WHO 진단: 정상 (Normal)");
            whoDiagnosisBadge.setStyle("-fx-background-color: #c6f6d5; -fx-text-fill: #22543d; -fx-padding: 6 12; -fx-font-weight: bold; -fx-background-radius: 12;");
        }

        if (currentDiagnosis.isHiraReimbursementEligible()) {
            reimbursementBadge.setText("보험 급여 인정 (T ≤ -2.5)");
            reimbursementBadge.setStyle("-fx-background-color: #c6f6d5; -fx-text-fill: #22543d; -fx-padding: 6 12; -fx-font-weight: bold; -fx-background-radius: 12;");
        } else {
            reimbursementBadge.setText("비급여 / 선별급여 대상 (T > -2.5)");
            reimbursementBadge.setStyle("-fx-background-color: #edf2f7; -fx-text-fill: #4a5568; -fx-padding: 6 12; -fx-font-weight: bold; -fx-background-radius: 12;");
        }

        // 5. Draft Report Text
        reportTextArea.setText(currentDiagnosis.getDraftReportText());
    }

    private void copyReportToClipboard() {
        if (reportTextArea == null || reportTextArea.getText().isBlank()) {
            showAlert("복사 실패", "복사할 소견서 내용이 없습니다.");
            return;
        }
        Clipboard clipboard = Clipboard.getSystemClipboard();
        ClipboardContent content = new ClipboardContent();
        content.putString(reportTextArea.getText());
        clipboard.setContent(content);
        statusLabel.setText("✅ 판독 소견서가 클립보드에 복사되었습니다. EMR 텍스트창에 Ctrl+V로 붙여넣으세요.");
    }

    private void handleSaveToEmr() {
        if (currentScanData == null || currentDiagnosis == null) {
            showAlert("저장 실패", "저장할 검사 데이터가 없습니다. 먼저 DICOM을 로드하세요.");
            return;
        }

        try {
            long examId = emrService.saveToEmr(currentScanData, currentDiagnosis);
            statusLabel.setText(String.format("✅ EMR DB 영속 저장 성공 (검사 ID: %d, 환자: %s)",
                    examId, currentScanData.getPatient().getName()));
            showAlert("저장 완료", String.format("검사 결과가 성공적으로 EMR 데이터베이스에 저장되었습니다.\n검사 일련번호: %d", examId));
        } catch (Exception e) {
            statusLabel.setText("EMR 저장 실패: " + e.getMessage());
            showAlert("저장 오류", "EMR 데이터베이스 저장 중 오류가 발생했습니다: " + e.getMessage());
        }
    }

    private void handleAddDenosumabDose() {
        if (currentScanData == null || currentScanData.getPatient().getPatientId() == null) {
            showAlert("오류", "먼저 환자 검사지를 로드하세요.");
            return;
        }

        LocalDate doseDate = lastDenosumabDatePicker.getValue();
        if (doseDate == null) {
            showAlert("입력 오류", "등록할 투여 일자를 선택하세요.");
            return;
        }

        try {
            String patientId = currentScanData.getPatient().getPatientId();
            emrService.recordDenosumabInjection(patientId, doseDate, currentDiagnosis != null ? currentDiagnosis.getWorstTScore() : null, "사용자 등록");
            triggerLiveReInterpretation();
            statusLabel.setText("✅ 데노수맙 투여 이력이 등록되었습니다: " + doseDate);
            showAlert("등록 완료", "데노수맙 투여 기록이 EMR DB에 저장되었습니다: " + doseDate);
        } catch (Exception e) {
            showAlert("오류", "데노수맙 이력 저장 실패: " + e.getMessage());
        }
    }

    private void showScoreBasisWarning() {
        if (currentDiagnosis == null || currentDiagnosis.getScoreBasis() == null) return;
        com.gdsemr.dexa.core.rules.ScoreBasisRules.Decision basis = currentDiagnosis.getScoreBasis();
        if (basis.basis() == com.gdsemr.dexa.core.rules.ScoreBasisRules.Basis.WHO_T_SCORE) return;

        String title = basis.requiresReview() ? "의사 확인 필요" : "판정 기준 안내 (Z-score)";
        String body = basis.requiresReview()
                ? "판정 기준을 자동으로 정할 수 없어 WHO 진단을 보류했습니다.\n사유: " + basis.reason()
                  + "\n\n폐경 여부 등 필요한 정보를 확인한 뒤 판정하십시오."
                : "이 환자는 T-score가 아닌 Z-score(연령 기대 범위) 기준으로 판정합니다.\n사유: " + basis.reason()
                  + "\n\nWHO 골다공증 분류를 적용하지 않습니다.";
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.initOwner(stage);
        alert.initModality(javafx.stage.Modality.WINDOW_MODAL);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(body);
        alert.setOnShown(event -> {
            Stage popup = (Stage) alert.getDialogPane().getScene().getWindow();
            popup.toFront();
            popup.requestFocus();
        });
        alert.showAndWait();
    }

    private void showAlert(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
