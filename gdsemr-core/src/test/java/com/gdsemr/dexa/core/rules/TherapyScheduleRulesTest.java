package com.gdsemr.dexa.core.rules;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TherapyScheduleRulesTest {

    private final TherapyScheduleRules checker = new TherapyScheduleRules();

    @Test
    @DisplayName("Compliant scan schedule: >= 365 days from previous scan and >= 180 days from Denosumab")
    void testCompliantScanSchedule() {
        LocalDate prevScanDate = LocalDate.of(2025, 11, 10);
        LocalDate lastDenoDate = LocalDate.of(2026, 5, 10);
        LocalDate currentScanDate = LocalDate.of(2026, 11, 16); // 371 days from scan, 190 days from deno

        List<TherapyScheduleRules.TherapyLogEntry> logs = List.of(
                new TherapyScheduleRules.TherapyLogEntry(TherapyScheduleRules.EventType.DXA_SCAN, prevScanDate, null, false, "1차 검사"),
                new TherapyScheduleRules.TherapyLogEntry(TherapyScheduleRules.EventType.DENOSUMAB_INJECTION, lastDenoDate, "Prolia", false, "1차 투여")
        );

        TherapyScheduleRules.ScheduleCheckResult result = checker.evaluateScanSchedule(currentScanDate, logs);

        assertThat(result.followupIntervalCompliant()).isTrue();
        assertThat(result.postDenosumabTimingCompliant()).isTrue();
        assertThat(result.claimRiskAlerts()).isEmpty();
        assertThat(result.recommendedNextDenosumabDate()).isEqualTo(lastDenoDate.plusDays(180));
    }

    @Test
    @DisplayName("Early scan within 28-day window without documented reason generates audit warning")
    void testEarlyScanWithin28DaysWithoutReason() {
        LocalDate prevScanDate = LocalDate.of(2025, 12, 1);
        // Current scan performed on day 350 (15 days early, within 28 days)
        LocalDate currentScanDate = LocalDate.of(2026, 11, 16);

        List<TherapyScheduleRules.TherapyLogEntry> logs = List.of(
                new TherapyScheduleRules.TherapyLogEntry(TherapyScheduleRules.EventType.DXA_SCAN, prevScanDate, null, false, null)
        );

        TherapyScheduleRules.ScheduleCheckResult result = checker.evaluateScanSchedule(currentScanDate, logs);

        assertThat(result.followupIntervalCompliant()).isFalse();
        assertThat(result.claimRiskAlerts()).anyMatch(a -> a.contains("4주 이내 조기검사 사유가 진료기록지에 기재되었는지 확인하세요"));
    }

    @Test
    @DisplayName("Early scan within 28-day window with documented reason is accepted with note")
    void testEarlyScanWithin28DaysWithReason() {
        LocalDate prevScanDate = LocalDate.of(2025, 12, 1);
        LocalDate currentScanDate = LocalDate.of(2026, 11, 16);

        List<TherapyScheduleRules.TherapyLogEntry> logs = List.of(
                new TherapyScheduleRules.TherapyLogEntry(TherapyScheduleRules.EventType.DXA_SCAN, prevScanDate, null, false, null),
                new TherapyScheduleRules.TherapyLogEntry(TherapyScheduleRules.EventType.DXA_SCAN, currentScanDate, null, true, "장기 출국으로 인한 조기검사")
        );

        TherapyScheduleRules.ScheduleCheckResult result = checker.evaluateScanSchedule(currentScanDate, logs);

        assertThat(result.followupIntervalCompliant()).isTrue();
        assertThat(result.scheduleNotes()).anyMatch(n -> n.contains("조기검사 사유 기재 확인"));
    }

    @Test
    @DisplayName("Early scan exceeding 28-day window is strictly flagged as non-compliant")
    void testEarlyScanExceeding28Days() {
        LocalDate prevScanDate = LocalDate.of(2026, 3, 1);
        LocalDate currentScanDate = LocalDate.of(2026, 11, 16); // ~260 days (< 365, > 28 days early)

        List<TherapyScheduleRules.TherapyLogEntry> logs = List.of(
                new TherapyScheduleRules.TherapyLogEntry(TherapyScheduleRules.EventType.DXA_SCAN, prevScanDate, null, false, null)
        );

        TherapyScheduleRules.ScheduleCheckResult result = checker.evaluateScanSchedule(currentScanDate, logs);

        assertThat(result.followupIntervalCompliant()).isFalse();
        assertThat(result.claimRiskAlerts()).anyMatch(a -> a.contains("4주 조기 허용 범위를 초과했습니다"));
    }

    @Test
    @DisplayName("Scan earlier than 180 days after Denosumab flags postDenosumab timing risk")
    void testPostDenosumabTimingViolation() {
        LocalDate lastDenoDate = LocalDate.of(2026, 8, 1); // ~107 days ago (< 180)
        LocalDate currentScanDate = LocalDate.of(2026, 11, 16);

        List<TherapyScheduleRules.TherapyLogEntry> logs = List.of(
                new TherapyScheduleRules.TherapyLogEntry(TherapyScheduleRules.EventType.DENOSUMAB_INJECTION, lastDenoDate, "Prolia", false, null)
        );

        TherapyScheduleRules.ScheduleCheckResult result = checker.evaluateScanSchedule(currentScanDate, logs);

        assertThat(result.postDenosumabTimingCompliant()).isFalse();
        assertThat(result.claimRiskAlerts()).anyMatch(a -> a.contains("마지막 투여일로부터 6개월(180일) 경과 시점이 원칙입니다"));
    }

    @Test
    @DisplayName("Denosumab injection interval validation checks 180-day interval and 28-day early tolerance")
    void testValidateDenosumabInjectionInterval() {
        LocalDate prev = LocalDate.of(2026, 5, 1);

        // 1. > 28 days early (e.g. 140 days)
        List<String> issuesOverLimit = checker.validateDenosumabInjectionInterval(prev, prev.plusDays(140), false);
        assertThat(issuesOverLimit).anyMatch(i -> i.contains("허용 조기투여 범위(28일)를 초과했습니다"));

        // 2. within 28 days (e.g. 160 days) without reason
        List<String> issuesWithinLimitNoReason = checker.validateDenosumabInjectionInterval(prev, prev.plusDays(160), false);
        assertThat(issuesWithinLimitNoReason).anyMatch(i -> i.contains("불가피한 사유 기재 여부를 확인하세요"));

        // 3. within 28 days with reason noted
        List<String> issuesWithReason = checker.validateDenosumabInjectionInterval(prev, prev.plusDays(160), true);
        assertThat(issuesWithReason).isEmpty();

        // 4. exactly or over 180 days
        List<String> issuesCompliant = checker.validateDenosumabInjectionInterval(prev, prev.plusDays(180), false);
        assertThat(issuesCompliant).isEmpty();
    }

    @Test
    @DisplayName("Early-scan reason is checked on the CURRENT scan: a reason on the previous scan must not suppress the alert")
    void testEarlyScanReasonOnPreviousScanDoesNotSuppressAlert() {
        LocalDate prevScanDate = LocalDate.of(2025, 12, 1);
        LocalDate currentScanDate = LocalDate.of(2026, 11, 16); // 350 days: 15 days early, within 28-day window

        List<TherapyScheduleRules.TherapyLogEntry> logs = List.of(
                new TherapyScheduleRules.TherapyLogEntry(TherapyScheduleRules.EventType.DXA_SCAN, prevScanDate, null, true, "이전 검사 조기 사유")
        );

        TherapyScheduleRules.ScheduleCheckResult result = checker.evaluateScanSchedule(currentScanDate, logs);

        assertThat(result.followupIntervalCompliant()).isFalse();
        assertThat(result.claimRiskAlerts()).anyMatch(a -> a.contains("4주 이내 조기검사 사유가 진료기록지에 기재되었는지 확인하세요"));
    }
}
