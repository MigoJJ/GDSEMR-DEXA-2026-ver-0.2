package com.gdsemr.dexa.core.rules;

import com.gdsemr.dexa.core.model.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Master interpretation engine that coordinates lumbar spine, femur, WHO criteria,
 * and HIRA reimbursement rules into a finalized diagnosis and formatted draft report.
 */
public class DxaInterpretationEngine {

    private final LumbarSpineRuleEngine lumbarRuleEngine;
    private final FemurRuleEngine femurRuleEngine;
    private final WhoRuleEngine whoRuleEngine;
    private final DenosumabRuleEngine denosumabRuleEngine;
    private final ScoreBasisRules scoreBasisRules = new ScoreBasisRules();

    public DxaInterpretationEngine() {
        this.lumbarRuleEngine = new LumbarSpineRuleEngine();
        this.femurRuleEngine = new FemurRuleEngine();
        this.whoRuleEngine = new WhoRuleEngine();
        this.denosumabRuleEngine = new DenosumabRuleEngine();
    }

    public DxaInterpretationEngine(LumbarSpineRuleEngine lumbarRuleEngine,
                                 FemurRuleEngine femurRuleEngine,
                                 WhoRuleEngine whoRuleEngine,
                                 DenosumabRuleEngine denosumabRuleEngine) {
        this.lumbarRuleEngine = lumbarRuleEngine;
        this.femurRuleEngine = femurRuleEngine;
        this.whoRuleEngine = whoRuleEngine;
        this.denosumabRuleEngine = denosumabRuleEngine;
    }

    static String scoreBasisLabel(OverallDxaDiagnosis diag) {
        if (diag.getScoreBasis() == null) return "미정";
        return switch (diag.getScoreBasis().basis()) {
            case WHO_T_SCORE -> "T-score (WHO 분류 적용)";
            case Z_SCORE_AGE_RANGE -> "Z-score (연령 기대 범위, WHO 분류 미적용)";
            case REVIEW_REQUIRED -> "판정 보류 (" + diag.getScoreBasis().reason() + ")";
        };
    }

    private void addPatientHistorySummary(OverallDxaDiagnosis diagnosis, PatientInfo patient) {
        if (patient == null) return;
        if (patient.isFractureHistory()) diagnosis.addClinicalSummaryPoint("[임상 정보] 골절 여부: 있음 (입력값)");
        if (patient.isKidneyStone()) diagnosis.addClinicalSummaryPoint("[임상 정보] 신장결석: 있음 (입력값)");
        if (patient.isTahOperation()) diagnosis.addClinicalSummaryPoint("[임상 정보] 자궁적출술(TAH) 시행 (입력값)");
        if (patient.isOnHrt()) diagnosis.addClinicalSummaryPoint("[임상 정보] 호르몬 치료(HRT) 복용 중 (입력값)");
        if (patient.isBilateralOophorectomy()) diagnosis.addClinicalSummaryPoint("[임상 정보] 양측 난소 적출 (입력값)");
    }

    /**
     * Z-score basis: the lowest Z among the diagnostic sites (lumbar composite row, femoral neck, total hip).
     * Wards and trochanter are excluded (DIAG-SITE-01).
     */
    private void addZScoreSummary(OverallDxaDiagnosis diagnosis, LumbarEvaluationResult lumbar, FemurData femurData) {
        Double zMin = null;
        String zRegion = null;
        if (lumbar.isSpineUsable() && lumbar.getSelectedScore() != null && lumbar.getSelectedScore().getZScore() != null) {
            zMin = lumbar.getSelectedScore().getZScore();
            String spineScope = lumbar.getEvaluatedScope() != null ? lumbar.getEvaluatedScope()
                    : (lumbar.getSelectedCombination() != null ? lumbar.getSelectedCombination().getLabel() : "");
            zRegion = "AP Spine " + spineScope;
        }
        Double[] femurZ = {
                femurData.getNeck() != null ? femurData.getNeck().getZScore() : null,
                femurData.getTotal() != null ? femurData.getTotal().getZScore() : null
        };
        String[] femurLabel = {"Femur Neck", "Femur Total"};
        for (int i = 0; i < femurZ.length; i++) {
            if (femurZ[i] != null && (zMin == null || femurZ[i] < zMin)) {
                zMin = femurZ[i];
                zRegion = femurLabel[i];
            }
        }
        if (zMin == null) {
            diagnosis.addAuditCheckpoint("Z-score 판정 대상이나 사용할 Z-score가 없음");
            return;
        }
        diagnosis.setWorstZScore(zMin);
        diagnosis.setWorstZRegion(zRegion);
        if (zMin <= -2.0) {
            diagnosis.addClinicalSummaryPoint(String.format("Z-score %.1f: 연령 기대치 이하 (below the expected range for age). 2차성 원인 검토를 권고함.", zMin));
        } else {
            diagnosis.addClinicalSummaryPoint(String.format("Z-score %.1f: 연령 기대 범위 이내.", zMin));
        }
    }

    public OverallDxaDiagnosis interpret(DxaScanData scanData,
                                         List<LumbarClinicalFlag> clinicalFlags,
                                         DenosumabAdministrationRecord lastDenosumabRecord,
                                         LocalDate evaluationDate) {
        return interpret(scanData, clinicalFlags, lastDenosumabRecord, null, evaluationDate);
    }

    public OverallDxaDiagnosis interpret(DxaScanData scanData,
                                         List<LumbarClinicalFlag> clinicalFlags,
                                         DenosumabAdministrationRecord lastDenosumabRecord,
                                         LocalDate priorDxaDate,
                                         LocalDate evaluationDate) {
        if (scanData == null) {
            throw new IllegalArgumentException("DxaScanData cannot be null");
        }

        OverallDxaDiagnosis diagnosis = new OverallDxaDiagnosis();

        // 1. Evaluate Lumbar Spine
        LumbarEvaluationResult lumbarResult = lumbarRuleEngine.evaluate(scanData.getLumbarSpine(), clinicalFlags);
        diagnosis.setLumbarEvaluation(lumbarResult);

        // 2. Evaluate Femur
        FemurEvaluationResult femurResult = femurRuleEngine.evaluate(scanData.getFemur());
        diagnosis.setFemurEvaluation(femurResult);

        // 3. Determine lowest T-score & region between valid Spine and Femur
        Double spineT = (lumbarResult.isSpineUsable() && lumbarResult.getSelectedScore() != null)
                ? lumbarResult.getSelectedScore().getTScore() : null;
        Double femurT = (femurResult.getSelectedScore() != null)
                ? femurResult.getSelectedScore().getTScore() : null;

        String worstRegion = "";
        Double worstT = null;
        Double worstBmd = null;
        String spineScopeLabel = lumbarResult.getEvaluatedScope() != null ? lumbarResult.getEvaluatedScope()
                : (lumbarResult.getSelectedCombination() != null ? lumbarResult.getSelectedCombination().getLabel() : "");

        if (spineT != null && femurT != null) {
            if (spineT <= femurT) {
                worstT = spineT;
                worstRegion = "AP Spine " + spineScopeLabel;
                worstBmd = lumbarResult.getSelectedScore().getBmd();
            } else {
                worstT = femurT;
                worstRegion = "Femur " + femurResult.getSelectedRegion();
                worstBmd = femurResult.getSelectedScore().getBmd();
            }
        } else if (spineT != null) {
            worstT = spineT;
            worstRegion = "AP Spine " + spineScopeLabel;
            worstBmd = lumbarResult.getSelectedScore().getBmd();
        } else if (femurT != null) {
            worstT = femurT;
            worstRegion = "Femur " + femurResult.getSelectedRegion();
            worstBmd = femurResult.getSelectedScore().getBmd();
            if (!lumbarResult.isSpineUsable()) {
                diagnosis.addClinicalSummaryPoint("[요추 배제] 요추 분절 심사기준 미달로 대퇴골 단독 기준으로 종합 진단함.");
            }
        }

        diagnosis.setWorstTScore(worstT);
        diagnosis.setWorstBmd(worstBmd);
        diagnosis.setWorstRegion(worstRegion);

        // 4. Score basis (SCORE-SEL-01), then WHO Classification & HIRA Reimbursement Eligibility
        ScoreBasisRules.Decision basis = scoreBasisRules.evaluate(scanData.getPatient());
        diagnosis.setScoreBasis(basis);
        if (basis.basis() == ScoreBasisRules.Basis.WHO_T_SCORE && worstT != null) {
            // WHO class uses the clinical (ISCD) worst T.
            WhoClassification classification = whoRuleEngine.classify(worstT);
            diagnosis.setWhoClassification(classification);

            // Reimbursement uses the HIRA basis (LUMBAR-HIRA-2025): spine arithmetic mean, never the composite row.
            Double spineHiraT = lumbarResult.isSpineUsable() ? lumbarResult.getMeanTScore() : null;
            Double hiraWorstT = (spineHiraT != null && femurT != null) ? Math.min(spineHiraT, femurT)
                    : (spineHiraT != null ? spineHiraT : femurT);
            diagnosis.setHiraReimbursementTScore(hiraWorstT);
            boolean isEligible = hiraWorstT != null && hiraWorstT <= -2.5; // 골다공증 치료제 급여 기준 (T-score <= -2.5)
            diagnosis.setHiraReimbursementEligible(isEligible);
        } else if (basis.basis() == ScoreBasisRules.Basis.Z_SCORE_AGE_RANGE) {
            addZScoreSummary(diagnosis, lumbarResult, scanData.getFemur());
        } else {
            diagnosis.addAuditCheckpoint("판정 보류: " + basis.reason());
        }

        addPatientHistorySummary(diagnosis, scanData.getPatient());

        // 5. Denosumab & Follow-up Timeline Evaluation
        DenosumabEvaluationResult denosumabResult = denosumabRuleEngine.evaluate(
                lastDenosumabRecord,
                (priorDxaDate != null ? priorDxaDate : (scanData.getExam() != null ? scanData.getExam().getExamDate() : null)),
                evaluationDate
        );
        diagnosis.setDenosumabEvaluation(denosumabResult);

        // 6. Generate Clinical Draft Report
        String report = buildDraftReport(scanData, diagnosis);
        diagnosis.setDraftReportText(report);

        return diagnosis;
    }

    private String buildDraftReport(DxaScanData scanData, OverallDxaDiagnosis diag) {
        StringBuilder sb = new StringBuilder();
        PatientInfo p = scanData.getPatient();
        DxaExamInfo e = scanData.getExam();
        LumbarEvaluationResult l = diag.getLumbarEvaluation();
        sb.append("판정 기준: ").append(scoreBasisLabel(diag)).append("\n");
        FemurEvaluationResult f = diag.getFemurEvaluation();
        DenosumabEvaluationResult d = diag.getDenosumabEvaluation();

        sb.append("====================================================================\n");
        sb.append("                 [GDSEMR-DEXA-2026] 골밀도 판독 소견서              \n");
        sb.append("====================================================================\n");
        sb.append(String.format("환자번호: %-12s 성명: %-8s 성별/연령: %s/%.1f세\n",
                maskPatientId(p.getPatientId()), safeStr(p.getName()), safeStr(p.getSex()), p.getAgeYears() != null ? p.getAgeYears() : 0.0));
        sb.append(String.format("신장/체중: %.1f cm / %.1f kg  생년월일: %s\n",
                p.getHeightCm() != null ? p.getHeightCm() : 0.0,
                p.getWeightKg() != null ? p.getWeightKg() : 0.0,
                p.getBirthDate() != null ? p.getBirthDate().toString() : "-"));
        sb.append(String.format("검사일자: %-12s 장비/기관: %s (%s) / %s\n",
                e.getExamDate() != null ? e.getExamDate().toString() : "-",
                safeStr(e.getEquipmentModel()), safeStr(e.getManufacturer()), safeStr(e.getHospitalName())));

        // Clinical History & Risk Factors
        List<String> histNotes = new ArrayList<>();
        String sex = p.getSex() == null ? "" : p.getSex().strip().toUpperCase();
        boolean isMale = sex.startsWith("M") || sex.equals("남") || sex.equals("남성");

        if (isMale) {
            histNotes.add("성별 구분: 남성 (폐경 해당 없음; 연령 기준 T/Z score 판정)");
        } else {
            if (p.getPostmenopausal() != null) {
                histNotes.add("폐경 상태: " + (p.getPostmenopausal() ? "폐경 후 (Postmenopausal)" : "폐경 전 (Premenopausal)"));
            } else if (p.getAgeYears() != null && p.getAgeYears() < 40.0) {
                histNotes.add("폐경 상태: 40세 미만 (폐경 전 기준 적용)");
            } else if (p.getSex() != null && (p.getSex().startsWith("F") || p.getSex().equals("여"))) {
                histNotes.add("폐경 상태: 미입력 (의사 확인 필요)");
            }
            if (p.isBilateralOophorectomy()) histNotes.add("양측 난소 적출(BSO): 있음 (수술적 폐경 인정)");
            if (p.isTahOperation()) histNotes.add("자궁적출술(TAH): 시행");
        }
        if (p.isFractureHistory()) histNotes.add("골절 기왕력: 있음 (골절 위험 고려)");
        if (p.isOnHrt()) histNotes.add("호르몬 대체요법(HRT): 복용 중");
        if (p.isKidneyStone()) histNotes.add("신장결석 병력: 있음 (칼슘제 투여 시 주의)");

        if (!histNotes.isEmpty()) {
            sb.append("--------------------------------------------------------------------\n");
            sb.append("[임상 정보 및 위험 요인]\n");
            for (String note : histNotes) {
                sb.append("▶ ").append(note).append("\n");
            }
        }

        sb.append("--------------------------------------------------------------------\n");
        sb.append("[1. 측정 부위별 세부 수치]\n");

        // Spine
        sb.append("▶ 요추 (AP Spine):\n");
        LumbarSpineData spine = scanData.getLumbarSpine();
        for (SpineVertebra v : SpineVertebra.allLevels()) {
            BoneScore s = spine.getVertebraScore(v);
            if (s != null) {
                boolean isExcl = l.getExcludedVertebrae() != null && l.getExcludedVertebrae().contains(v);
                String exclNote = "";
                if (isExcl) {
                    LumbarClinicalFlag flag = l.getExclusionFlags() != null ? l.getExclusionFlags().get(v) : null;
                    String reasonText = flag != null && flag.getDetail() != null && !flag.getDetail().isBlank()
                            ? flag.getDetail()
                            : (flag != null && flag.getReason() != null ? flag.getReason().getDescription() : "배제됨");
                    exclNote = String.format(" [배제: %s]", reasonText);
                }
                sb.append(String.format("   - %-4s : BMD %-6.3f g/cm²  |  T-score %-5.1f  |  Z-score %-5.1f%s\n",
                        v.getLabel(), s.getBmd() != null ? s.getBmd() : 0.0,
                        s.getTScore() != null ? s.getTScore() : 0.0,
                        s.getZScore() != null ? s.getZScore() : 0.0,
                        exclNote));
            }
        }
        if (l.getSelectedScore() != null) {
            String scopeLabel = l.getEvaluatedScope() != null ? l.getEvaluatedScope()
                    : (l.getSelectedCombination() != null ? l.getSelectedCombination().getLabel() : "유효 분절");
            // HIRA (심사) values: arithmetic mean of valid segments (LUMBAR-HIRA-2025)
            sb.append(String.format("   => 요추 심사 평가치 (%s): BMD %.3f g/cm², T-score %.1f (심평원 공고 제2025-132호 산술평균)\n",
                    scopeLabel,
                    l.getMeanBmd() != null ? l.getMeanBmd() : 0.0,
                    l.getMeanTScore() != null ? l.getMeanTScore() : 0.0));
            // Clinical (ISCD) value used for WHO classification (LUMBAR-ISCD-01)
            sb.append(String.format("      [요추 임상 진단 T (ISCD)]: %.1f\n",
                    l.getSelectedScore().getTScore() != null ? l.getSelectedScore().getTScore() : 0.0));
            if (l.getReferenceCompositeScore() != null && l.getSelectedCombination() != null) {
                sb.append(String.format("      [장비 복합 행 참고치 (%s)]: BMD %.3f g/cm², T-score %.1f, Z-score %.1f\n",
                        l.getSelectedCombination().getLabel(),
                        l.getReferenceCompositeScore().getBmd() != null ? l.getReferenceCompositeScore().getBmd() : 0.0,
                        l.getReferenceCompositeScore().getTScore() != null ? l.getReferenceCompositeScore().getTScore() : 0.0,
                        l.getReferenceCompositeScore().getZScore() != null ? l.getReferenceCompositeScore().getZScore() : 0.0));
            }
        }

        // Femur
        sb.append("▶ 대퇴골 (Femur - Left):\n");
        FemurData femur = scanData.getFemur();
        if (femur.getNeck() != null) {
            sb.append(String.format("   - Neck  : BMD %-6.3f g/cm²  |  T-score %-5.1f  |  Z-score %-5.1f\n",
                    femur.getNeck().getBmd() != null ? femur.getNeck().getBmd() : 0.0,
                    femur.getNeck().getTScore() != null ? femur.getNeck().getTScore() : 0.0,
                    femur.getNeck().getZScore() != null ? femur.getNeck().getZScore() : 0.0));
        }
        if (femur.getTotal() != null) {
            sb.append(String.format("   - Total : BMD %-6.3f g/cm²  |  T-score %-5.1f  |  Z-score %-5.1f\n",
                    femur.getTotal().getBmd() != null ? femur.getTotal().getBmd() : 0.0,
                    femur.getTotal().getTScore() != null ? femur.getTotal().getTScore() : 0.0,
                    femur.getTotal().getZScore() != null ? femur.getTotal().getZScore() : 0.0));
        }
        if (femur.getWards() != null) {
            sb.append(String.format("   - Wards : BMD %-6.3f g/cm²  |  T-score %-5.1f (참고용, 단독인정불가)\n",
                    femur.getWards().getBmd() != null ? femur.getWards().getBmd() : 0.0,
                    femur.getWards().getTScore() != null ? femur.getWards().getTScore() : 0.0));
        }

        sb.append("--------------------------------------------------------------------\n");
        sb.append("[2. 심평원(HIRA) 심사기준 적합성 검토]\n");
        sb.append("▶ 요추 평가: ").append(l.getAuditRationale()).append("\n");
        if (!l.isSpineUsable()) {
            sb.append("   ※ 경고: 요추 적합 분절 미달로 요추 T-score 청구 불가.\n");
        }
        if (f.getRationale() != null) {
            sb.append("▶ 대퇴 평가: ").append(f.getRationale()).append("\n");
        }
        for (String w : l.getWarnings()) {
            sb.append("   ! ").append(w).append("\n");
        }
        for (String w : f.getWarnings()) {
            sb.append("   ! ").append(w).append("\n");
        }

        sb.append("--------------------------------------------------------------------\n");
        sb.append("[3. 종합 진단 및 급여 적정성 판정]\n");
        ScoreBasisRules.Basis basis = diag.getScoreBasis() != null ? diag.getScoreBasis().basis() : null;
        if (basis == ScoreBasisRules.Basis.Z_SCORE_AGE_RANGE) {
            Double z = diag.getWorstZScore();
            sb.append("▶ 판정 기준: Z-score (연령 기대 범위)\n");
            sb.append(String.format("▶ 최저 Z-score: %s (부위: %s, 참고 T-score %s)\n",
                    z != null ? String.format("%.1f", z) : "-", diag.getWorstZRegion(),
                    diag.getWorstTScore() != null ? String.format("%.1f", diag.getWorstTScore()) : "-"));
            if (z != null && z <= -2.0) {
                sb.append("▶ 연령 판정: 연령 기대치 이하 (below the expected range for age). 2차성 원인 검토를 권고함.\n");
            } else if (z != null) {
                sb.append("▶ 연령 판정: 연령 기대 범위 이내.\n");
            }
            sb.append("▶ WHO 진단 분류  : 미적용 (Z-score 기준)\n");
            sb.append("▶ 급여 인정 여부 : 해당 없음 (Z-score 기준 판정, 의사 확인 필요)\n");
        } else if (basis == ScoreBasisRules.Basis.REVIEW_REQUIRED) {
            sb.append("▶ 판정 기준: 보류 (").append(diag.getScoreBasis().reason()).append(")\n");
            sb.append(String.format("▶ 참고 T-score: %s (판정에 사용하지 않음)\n",
                    diag.getWorstTScore() != null ? String.format("%.1f", diag.getWorstTScore()) : "-"));
            sb.append("▶ WHO 진단 분류  : 미산정 (의사 확인 필요)\n");
            sb.append("▶ 급여 인정 여부 : 판정 보류 (의사 확인 필요)\n");
        } else {
            sb.append("▶ 판정 기준: T-score (WHO)\n");
            sb.append(String.format("▶ 최저 골밀도 부위: %s (임상 T-score: %.1f, BMD: %.3f g/cm²)\n",
                    diag.getWorstRegion(),
                    diag.getWorstTScore() != null ? diag.getWorstTScore() : 0.0,
                    diag.getWorstBmd() != null ? diag.getWorstBmd() : 0.0));
            sb.append(String.format("▶ WHO 진단 분류  : %s\n",
                    diag.getWhoClassification() != null ? diag.getWhoClassification().getKoreanLabel() : "-"));
            sb.append(String.format("▶ 급여 인정 여부 : %s (심평원 기준 T-score: %s)\n",
                    diag.isHiraReimbursementEligible() ? "보험 급여 인정 (T-score ≤ -2.5)" : "선별/비급여 대상 (T-score > -2.5)",
                    diag.getHiraReimbursementTScore() != null ? String.format("%.1f", diag.getHiraReimbursementTScore()) : "-"));
        }

        if (d != null && (d.getLastAdministrationDate() != null || (d.getTimelineSummary() != null && !d.getTimelineSummary().isEmpty()))) {
            sb.append("--------------------------------------------------------------------\n");
            sb.append("[4. 데노수맙(프롤리아) 및 추적검사 주기 점검]\n");
            if (d.getLastAdministrationDate() != null) {
                sb.append(String.format("▶ 직전 투여일: %s (경과일수: %d일)\n",
                        d.getLastAdministrationDate(), d.getDaysSinceLastAdministration() != null ? d.getDaysSinceLastAdministration() : 0));
            }
            if (d.getNextEligibleAdministrationDate() != null) {
                sb.append(String.format("▶ 차기 투여 권고일 (180일 주기): %s\n", d.getNextEligibleAdministrationDate()));
            }
            if (d.getTimelineSummary() != null && !d.getTimelineSummary().isEmpty()) {
                sb.append("▶ 투여 일정 요약: ").append(d.getTimelineSummary()).append("\n");
            }
            for (String alert : d.getAlerts()) {
                sb.append("   ! ").append(alert).append("\n");
            }
        }
        sb.append("====================================================================\n");

        return sb.toString();
    }

    static String maskPatientId(String id) {
        if (id == null) return "-";
        return id.matches("\\d{6}-\\d{7}") ? id.substring(0, 7) + "*******" : id;
    }

    private String safeStr(String s) {
        return s != null ? s : "-";
    }
}
