package com.gdsemr.dexa.core.model;

import java.util.*;

/**
 * Result of evaluating AP Spine according to HIRA guidelines.
 */
public class LumbarEvaluationResult {
    private boolean isSpineUsable = true;
    private Set<SpineVertebra> includedVertebrae = new HashSet<>();
    private Set<SpineVertebra> excludedVertebrae = new HashSet<>();
    private Map<SpineVertebra, LumbarClinicalFlag> exclusionFlags = new EnumMap<>(SpineVertebra.class);
    private SpineCombination selectedCombination;
    private BoneScore selectedScore;
    private BoneScore meanScore;
    private BoneScore clinicalDiagnosticScore;
    private BoneScore referenceCompositeScore;
    private Double meanTScore;
    private Double meanBmd;
    private Double meanZScore;
    private Double clinicalTScore;
    private boolean hasUnreviewedVertebrae = false;
    private String evaluatedScope;
    private boolean cutRiskAlert = false;
    private List<String> warnings = new ArrayList<>();
    private String auditRationale = "";

    public LumbarEvaluationResult() {
    }

    public boolean isSpineUsable() {
        return isSpineUsable;
    }

    public void setSpineUsable(boolean spineUsable) {
        isSpineUsable = spineUsable;
    }

    public Set<SpineVertebra> getIncludedVertebrae() {
        return includedVertebrae;
    }

    public void setIncludedVertebrae(Set<SpineVertebra> includedVertebrae) {
        this.includedVertebrae = includedVertebrae != null ? includedVertebrae : new HashSet<>();
    }

    public Set<SpineVertebra> getExcludedVertebrae() {
        return excludedVertebrae;
    }

    public void setExcludedVertebrae(Set<SpineVertebra> excludedVertebrae) {
        this.excludedVertebrae = excludedVertebrae != null ? excludedVertebrae : new HashSet<>();
    }

    public Map<SpineVertebra, LumbarClinicalFlag> getExclusionFlags() {
        return exclusionFlags;
    }

    public void setExclusionFlags(Map<SpineVertebra, LumbarClinicalFlag> exclusionFlags) {
        this.exclusionFlags = exclusionFlags != null ? exclusionFlags : new EnumMap<>(SpineVertebra.class);
    }

    public SpineCombination getSelectedCombination() {
        return selectedCombination;
    }

    public void setSelectedCombination(SpineCombination selectedCombination) {
        this.selectedCombination = selectedCombination;
    }

    public BoneScore getSelectedScore() {
        return selectedScore;
    }

    public void setSelectedScore(BoneScore selectedScore) {
        this.selectedScore = selectedScore;
    }

    public BoneScore getMeanScore() {
        return meanScore;
    }

    public void setMeanScore(BoneScore meanScore) {
        this.meanScore = meanScore;
    }

    public BoneScore getClinicalDiagnosticScore() {
        return clinicalDiagnosticScore;
    }

    public void setClinicalDiagnosticScore(BoneScore clinicalDiagnosticScore) {
        this.clinicalDiagnosticScore = clinicalDiagnosticScore;
    }

    public Double getClinicalTScore() {
        return clinicalTScore;
    }

    public void setClinicalTScore(Double clinicalTScore) {
        this.clinicalTScore = clinicalTScore;
    }

    public boolean hasUnreviewedVertebrae() {
        return hasUnreviewedVertebrae;
    }

    public void setHasUnreviewedVertebrae(boolean hasUnreviewedVertebrae) {
        this.hasUnreviewedVertebrae = hasUnreviewedVertebrae;
    }

    public boolean isCutRiskAlert() {
        return cutRiskAlert;
    }

    public void setCutRiskAlert(boolean cutRiskAlert) {
        this.cutRiskAlert = cutRiskAlert;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<String> warnings) {
        this.warnings = warnings != null ? warnings : new ArrayList<>();
    }

    public void addWarning(String warning) {
        if (this.warnings == null) {
            this.warnings = new ArrayList<>();
        }
        this.warnings.add(warning);
    }

    public BoneScore getReferenceCompositeScore() {
        return referenceCompositeScore;
    }

    public void setReferenceCompositeScore(BoneScore referenceCompositeScore) {
        this.referenceCompositeScore = referenceCompositeScore;
    }

    public Double getMeanTScore() {
        return meanTScore;
    }

    public void setMeanTScore(Double meanTScore) {
        this.meanTScore = meanTScore;
    }

    public Double getMeanBmd() {
        return meanBmd;
    }

    public void setMeanBmd(Double meanBmd) {
        this.meanBmd = meanBmd;
    }

    public Double getMeanZScore() {
        return meanZScore;
    }

    public void setMeanZScore(Double meanZScore) {
        this.meanZScore = meanZScore;
    }

    public String getEvaluatedScope() {
        return evaluatedScope;
    }

    public void setEvaluatedScope(String evaluatedScope) {
        this.evaluatedScope = evaluatedScope;
    }

    public String getAuditRationale() {
        return auditRationale;
    }

    public void setAuditRationale(String auditRationale) {
        this.auditRationale = auditRationale;
    }
}
