package com.gdsemr.dexa.core.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Represents a single region's bone densitometry score (e.g. L1, L1-L4, Femur Neck, Total).
 */
public class BoneScore {
    private String region;
    private Double bmd; // g/cm²
    private Double youngAdultPercent; // %

    @JsonProperty("tScore")
    @JsonAlias({"tscore", "t_score"})
    private Double tScore;

    private Double ageMatchedPercent; // %

    @JsonProperty("zScore")
    @JsonAlias({"zscore", "z_score"})
    private Double zScore;

    private ConfidenceLevel confidenceLevel = ConfidenceLevel.HIGH;
    private List<String> parsingNotes = new ArrayList<>();

    public BoneScore() {
    }

    public BoneScore(String region, Double bmd, Double youngAdultPercent, Double tScore, Double ageMatchedPercent, Double zScore) {
        this.region = region;
        this.bmd = bmd;
        this.youngAdultPercent = youngAdultPercent;
        this.tScore = tScore;
        this.ageMatchedPercent = ageMatchedPercent;
        this.zScore = zScore;
        this.confidenceLevel = ConfidenceLevel.HIGH;
    }

    public static BoneScore of(String region, Double bmd, Double tScore, Double zScore) {
        return new BoneScore(region, bmd, null, tScore, null, zScore);
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public Double getBmd() {
        return bmd;
    }

    public void setBmd(Double bmd) {
        this.bmd = bmd;
    }

    public Double getYoungAdultPercent() {
        return youngAdultPercent;
    }

    public void setYoungAdultPercent(Double youngAdultPercent) {
        this.youngAdultPercent = youngAdultPercent;
    }

    @JsonProperty("tScore")
    public Double getTScore() {
        return tScore;
    }

    @JsonProperty("tScore")
    public void setTScore(Double tScore) {
        this.tScore = tScore;
    }

    public Double getAgeMatchedPercent() {
        return ageMatchedPercent;
    }

    public void setAgeMatchedPercent(Double ageMatchedPercent) {
        this.ageMatchedPercent = ageMatchedPercent;
    }

    @JsonProperty("zScore")
    public Double getZScore() {
        return zScore;
    }

    @JsonProperty("zScore")
    public void setZScore(Double zScore) {
        this.zScore = zScore;
    }

    public ConfidenceLevel getConfidenceLevel() {
        return confidenceLevel;
    }

    public void setConfidenceLevel(ConfidenceLevel confidenceLevel) {
        this.confidenceLevel = confidenceLevel;
    }

    public List<String> getParsingNotes() {
        return parsingNotes;
    }

    public void setParsingNotes(List<String> parsingNotes) {
        this.parsingNotes = parsingNotes != null ? parsingNotes : new ArrayList<>();
    }

    public void addNote(String note) {
        if (this.parsingNotes == null) {
            this.parsingNotes = new ArrayList<>();
        }
        this.parsingNotes.add(note);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        BoneScore boneScore = (BoneScore) o;
        return Objects.equals(region, boneScore.region) &&
                Objects.equals(bmd, boneScore.bmd) &&
                Objects.equals(tScore, boneScore.tScore) &&
                Objects.equals(zScore, boneScore.zScore);
    }

    @Override
    public int hashCode() {
        return Objects.hash(region, bmd, tScore, zScore);
    }

    @Override
    public String toString() {
        return "BoneScore{" +
                "region='" + region + '\'' +
                ", bmd=" + bmd +
                ", tScore=" + tScore +
                ", zScore=" + zScore +
                ", confidenceLevel=" + confidenceLevel +
                '}';
    }
}
