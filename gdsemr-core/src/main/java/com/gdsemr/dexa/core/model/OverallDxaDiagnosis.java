package com.gdsemr.dexa.core.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Comprehensive clinical interpretation result combining Spine, Femur, WHO classification,
 * reimbursement eligibility, and formatted EMR draft report.
 */
public class OverallDxaDiagnosis {
    private WhoClassification whoClassification;
    private Double worstTScore;
    private Double worstBmd;
    private String worstRegion;
    private boolean hiraReimbursementEligible; // T-score <= -2.5 for osteoporosis reimbursement
    private Double hiraReimbursementTScore;    // HIRA basis: min(spine arithmetic mean, femur)
    private LumbarEvaluationResult lumbarEvaluation;
    private FemurEvaluationResult femurEvaluation;
    private DenosumabEvaluationResult denosumabEvaluation;
    private List<String> clinicalSummaryPoints = new ArrayList<>();
    private List<String> auditCheckpoints = new ArrayList<>();
    private String draftReportText;
    private com.gdsemr.dexa.core.rules.ScoreBasisRules.Decision scoreBasis;
    private Double worstZScore;
    private String worstZRegion;

    public OverallDxaDiagnosis() {
    }

    public WhoClassification getWhoClassification() {
        return whoClassification;
    }

    public void setWhoClassification(WhoClassification whoClassification) {
        this.whoClassification = whoClassification;
    }

    public Double getWorstTScore() {
        return worstTScore;
    }

    public void setWorstTScore(Double worstTScore) {
        this.worstTScore = worstTScore;
    }

    public Double getWorstBmd() {
        return worstBmd;
    }

    public void setWorstBmd(Double worstBmd) {
        this.worstBmd = worstBmd;
    }

    public String getWorstRegion() {
        return worstRegion;
    }

    public void setWorstRegion(String worstRegion) {
        this.worstRegion = worstRegion;
    }

    public boolean isHiraReimbursementEligible() {
        return hiraReimbursementEligible;
    }

    public void setHiraReimbursementEligible(boolean hiraReimbursementEligible) {
        this.hiraReimbursementEligible = hiraReimbursementEligible;
    }

    /**
     * The T-score actually used for the HIRA reimbursement decision: the lower of the HIRA spine
     * arithmetic mean (LUMBAR-HIRA-2025) and the femur site. Kept separate from worstTScore, which is the
     * clinical (ISCD) value used for WHO classification.
     */
    public Double getHiraReimbursementTScore() {
        return hiraReimbursementTScore;
    }

    public void setHiraReimbursementTScore(Double hiraReimbursementTScore) {
        this.hiraReimbursementTScore = hiraReimbursementTScore;
    }

    public LumbarEvaluationResult getLumbarEvaluation() {
        return lumbarEvaluation;
    }

    public void setLumbarEvaluation(LumbarEvaluationResult lumbarEvaluation) {
        this.lumbarEvaluation = lumbarEvaluation;
    }

    public FemurEvaluationResult getFemurEvaluation() {
        return femurEvaluation;
    }

    public void setFemurEvaluation(FemurEvaluationResult femurEvaluation) {
        this.femurEvaluation = femurEvaluation;
    }

    public DenosumabEvaluationResult getDenosumabEvaluation() {
        return denosumabEvaluation;
    }

    public void setDenosumabEvaluation(DenosumabEvaluationResult denosumabEvaluation) {
        this.denosumabEvaluation = denosumabEvaluation;
    }

    public List<String> getClinicalSummaryPoints() {
        return clinicalSummaryPoints;
    }

    public void setClinicalSummaryPoints(List<String> clinicalSummaryPoints) {
        this.clinicalSummaryPoints = clinicalSummaryPoints != null ? clinicalSummaryPoints : new ArrayList<>();
    }

    public void addClinicalSummaryPoint(String point) {
        if (this.clinicalSummaryPoints == null) {
            this.clinicalSummaryPoints = new ArrayList<>();
        }
        this.clinicalSummaryPoints.add(point);
    }

    public List<String> getAuditCheckpoints() {
        return auditCheckpoints;
    }

    public void setAuditCheckpoints(List<String> auditCheckpoints) {
        this.auditCheckpoints = auditCheckpoints != null ? auditCheckpoints : new ArrayList<>();
    }

    public void addAuditCheckpoint(String point) {
        if (this.auditCheckpoints == null) {
            this.auditCheckpoints = new ArrayList<>();
        }
        this.auditCheckpoints.add(point);
    }

    public String getDraftReportText() {
        return draftReportText;
    }

    public void setDraftReportText(String draftReportText) {
        this.draftReportText = draftReportText;
    }

    public String getWorstZRegion() {
        return worstZRegion;
    }

    public void setWorstZRegion(String worstZRegion) {
        this.worstZRegion = worstZRegion;
    }

    public Double getWorstZScore() {
        return worstZScore;
    }

    public void setWorstZScore(Double worstZScore) {
        this.worstZScore = worstZScore;
    }

    public com.gdsemr.dexa.core.rules.ScoreBasisRules.Decision getScoreBasis() {
        return scoreBasis;
    }

    public void setScoreBasis(com.gdsemr.dexa.core.rules.ScoreBasisRules.Decision scoreBasis) {
        this.scoreBasis = scoreBasis;
    }
}
