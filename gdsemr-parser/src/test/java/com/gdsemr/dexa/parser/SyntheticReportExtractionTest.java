package com.gdsemr.dexa.parser;

import com.gdsemr.dexa.core.model.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the full parser on a synthetic report (no patient data) so the extraction pipeline is checked
 * in every build. Real-font accuracy is still covered only by the local-sample tests.
 */
@DisplayName("Lunar DPX parser on synthetic report (no patient data)")
class SyntheticReportExtractionTest {

    private static final LunarDpxDicomParser PARSER = new LunarDpxDicomParser();

    private static DxaScanData parse(SyntheticLunarReport report) throws Exception {
        return PARSER.parse(report.writeTemp());
    }

    static BoneScore row(DxaScanData d, String label) {
        return switch (label) {
            case "L1", "L2", "L3", "L4" -> d.getLumbarSpine().getVertebraScore(SpineVertebra.valueOf(label));
            case "Neck" -> d.getFemur().getNeck();
            case "Wards" -> d.getFemur().getWards();
            case "Troch" -> d.getFemur().getTroch();
            case "Shaft" -> d.getFemur().getShaft();
            case "Total" -> d.getFemur().getTotal();
            default -> d.getLumbarSpine().getCombinationScore(SpineCombination.fromLabel(label));
        };
    }

    private static Double num(String cell) {
        return "-".equals(cell) ? null : Double.valueOf(cell);
    }

    @Nested
    @DisplayName("Readable report")
    class Readable {

        @Test
        @DisplayName("Header comes from DICOM tags")
        void header() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard());
            assertThat(d.getPatient().getPatientId()).isEqualTo(SyntheticLunarReport.PATIENT_ID);
            assertThat(d.getPatient().getName()).isEqualTo(SyntheticLunarReport.PATIENT_NAME);
            assertThat(d.getPatient().getSex()).isEqualTo("M");
            assertThat(d.getPatient().getAgeYears()).isEqualTo(72.0);
            assertThat(d.getPatient().getHeightCm()).isEqualTo(168.0);
            assertThat(d.getPatient().getWeightKg()).isEqualTo(65.0);
            assertThat(d.getExam().getExamDate()).hasToString("2026-11-16");
            assertThat(d.getExam().getHospitalName()).isEqualTo(SyntheticLunarReport.HOSPITAL);
        }

        @Test
        @DisplayName("Every cell of all 15 rows (BMD, YA%, T, AM%, Z) is read exactly")
        void everyCellExact() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard());
            for (Map.Entry<String, List<String>> e : SyntheticLunarReport.defaultRows().entrySet()) {
                String label = e.getKey();
                List<String> c = e.getValue();
                BoneScore s = row(d, label);
                assertThat(s).as(label).isNotNull();
                assertThat(s.getBmd()).as(label + " BMD").isEqualTo(num(c.get(0)));
                assertThat(s.getYoungAdultPercent()).as(label + " YA%").isEqualTo(num(c.get(1)));
                assertThat(s.getTScore()).as(label + " T").isEqualTo(num(c.get(2)));
                assertThat(s.getAgeMatchedPercent()).as(label + " AM%").isEqualTo(num(c.get(3)));
                assertThat(s.getZScore()).as(label + " Z").isEqualTo(num(c.get(4)));
            }
        }

        @Test
        @DisplayName("L1-L4 and all six lumbar combinations land in the right slots")
        void lumbarSlots() throws Exception {
            LumbarSpineData spine = parse(SyntheticLunarReport.standard()).getLumbarSpine();
            assertThat(spine.getVertebraScores()).containsOnlyKeys(SpineVertebra.allLevels());
            assertThat(spine.getCombinationScores()).containsOnlyKeys(SpineCombination.values());
            assertThat(spine.getVertebraScore(SpineVertebra.L2).getTScore()).isEqualTo(-2.6);
            assertThat(spine.getCombinationScore(SpineCombination.L1_L4).getBmd()).isEqualTo(0.925);
            assertThat(spine.getCombinationScore(SpineCombination.L3_L4).getZScore()).isEqualTo(0.0);
        }

        @Test
        @DisplayName("Femur Neck, Wards, Troch, Shaft, Total land in the right slots; Shaft dashes are empty, not errors")
        void femurSlots() throws Exception {
            FemurData f = parse(SyntheticLunarReport.standard()).getFemur();
            assertThat(f.getNeck().getTScore()).isEqualTo(-2.7);
            assertThat(f.getWards().getBmd()).isEqualTo(0.410);
            assertThat(f.getTroch().getZScore()).isEqualTo(0.2);
            assertThat(f.getTotal().getTScore()).isEqualTo(-2.2);
            assertThat(f.getShaft().getBmd()).isEqualTo(0.810);
            assertThat(f.getShaft().getTScore()).isNull();
            assertThat(f.getShaft().getConfidenceLevel()).isNotEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
        }

        @Test
        @DisplayName("A clean report raises no review flags")
        void noFlags() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard());
            for (String label : SyntheticLunarReport.defaultRows().keySet()) {
                BoneScore s = row(d, label);
                assertThat(s.getConfidenceLevel()).as(label + " " + s.getParsingNotes()).isNotEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
            }
        }
    }

    @Nested
    @DisplayName("Unreadable or inconsistent values are flagged REQUIRES_REVIEW, never rewritten")
    class Review {

        @Test
        @DisplayName("Unreadable BMD glyphs: value left empty and flagged")
        void unreadableBmd() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard().cell("L3", 0, SyntheticLunarReport.UNREADABLE));
            BoneScore l3 = row(d, "L3");
            assertThat(l3.getBmd()).isNull();
            assertThat(l3.getConfidenceLevel()).isEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
            assertThat(l3.getParsingNotes()).anyMatch(n -> n.contains("BMD 판독 불가"));
            assertThat(l3.getTScore()).isEqualTo(-2.1);
            assertThat(row(d, "L2").getConfidenceLevel()).isNotEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
        }

        @Test
        @DisplayName("Unreadable T-score and Z-score: empty and flagged")
        void unreadableScores() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard()
                    .cell("Neck", 2, SyntheticLunarReport.UNREADABLE)
                    .cell("Total", 4, SyntheticLunarReport.UNREADABLE));
            assertThat(row(d, "Neck").getTScore()).isNull();
            assertThat(row(d, "Neck").getParsingNotes()).anyMatch(n -> n.contains("T-score 판독 불가"));
            assertThat(row(d, "Total").getZScore()).isNull();
            assertThat(row(d, "Total").getParsingNotes()).anyMatch(n -> n.contains("Z-score 판독 불가"));
        }

        @Test
        @DisplayName("Unreadable YA% / AM%: empty and flagged")
        void unreadablePercent() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard().cell("Wards", 1, SyntheticLunarReport.UNREADABLE));
            assertThat(row(d, "Wards").getYoungAdultPercent()).isNull();
            assertThat(row(d, "Wards").getConfidenceLevel()).isEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
        }

        @Test
        @DisplayName("T sign disagrees with YA%: flagged, printed value kept")
        void signMismatch() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard().cell("L2", 2, "2.6"));
            BoneScore l2 = row(d, "L2");
            assertThat(l2.getTScore()).isEqualTo(2.6);
            assertThat(l2.getConfidenceLevel()).isEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
            assertThat(l2.getParsingNotes()).anyMatch(n -> n.contains("부호"));
        }

        @Test
        @DisplayName("Z sign disagrees with AM%: flagged")
        void zSignMismatch() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard().cell("Troch", 4, "-0.2"));
            assertThat(row(d, "Troch").getZScore()).isEqualTo(-0.2);
            assertThat(row(d, "Troch").getConfidenceLevel()).isEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
        }

        @Test
        @DisplayName("Combination BMD far from its vertebrae mean: combination and members flagged")
        void combinationInconsistent() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard().cell("L1-L4", 0, "0.700"));
            BoneScore combo = row(d, "L1-L4");
            assertThat(combo.getBmd()).isEqualTo(0.700);
            assertThat(combo.getConfidenceLevel()).isEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
            for (String v : List.of("L1", "L2", "L3", "L4")) {
                assertThat(row(d, v).getConfidenceLevel()).as(v).isEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
            }
            assertThat(row(d, "L1-L2").getConfidenceLevel()).isNotEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
        }

        @Test
        @DisplayName("BMD outside 0.2-2.5 g/cm²: flagged")
        void bmdOutOfRange() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard().cell("Shaft", 0, "3.100"));
            assertThat(row(d, "Shaft").getBmd()).isEqualTo(3.1);
            assertThat(row(d, "Shaft").getParsingNotes()).anyMatch(n -> n.contains("범위 이탈"));
        }

        @Test
        @DisplayName("Wrong format (BMD with two decimals): flagged")
        void wrongFormat() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard().cell("Neck", 0, "0.64"));
            assertThat(row(d, "Neck").getBmd()).isNull();
            assertThat(row(d, "Neck").getConfidenceLevel()).isEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
        }

        @Test
        @DisplayName("Row with a missing cell: whole row flagged")
        void missingCell() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard().row("L4", "1.000", "81", "-1.8", "99"));
            BoneScore l4 = row(d, "L4");
            assertThat(l4.getConfidenceLevel()).isEqualTo(ConfidenceLevel.REQUIRES_REVIEW);
            assertThat(l4.getParsingNotes()).anyMatch(n -> n.contains("셀 수 불일치"));
            assertThat(l4.getTScore()).isNull();
        }
    }

    @Nested
    @DisplayName("Unverified layouts are not read")
    class Layout {

        @Test
        @DisplayName("Different software version: header read, table left empty")
        void otherSoftware() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard().tag(0x00181020, "13.60.034"));
            assertThat(d.getPatient().getPatientId()).isEqualTo(SyntheticLunarReport.PATIENT_ID);
            assertThat(d.getLumbarSpine().getVertebraScores()).isEmpty();
            assertThat(d.getFemur().getNeck()).isNull();
        }

        @Test
        @DisplayName("Different protocol (spine only): table left empty")
        void otherProtocol() throws Exception {
            DxaScanData d = parse(SyntheticLunarReport.standard().tag(0x00181030, "AP Spine"));
            assertThat(d.getLumbarSpine().getVertebraScores()).isEmpty();
        }
    }
}
