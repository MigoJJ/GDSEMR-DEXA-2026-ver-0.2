package com.gdsemr.dexa.core.rules;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public class TherapyScheduleRules {

    // Single source of truth for the day counts lives in DenosumabRuleEngine (the rule path used by the pipeline).
    public static final int DENOSUMAB_INTERVAL_DAYS = DenosumabRuleEngine.DENOSUMAB_INTERVAL_DAYS;   // 약 6개월 기준
    public static final int DENOSUMAB_EARLY_WINDOW_DAYS = DenosumabRuleEngine.EARLY_WINDOW_DAYS;     // 불가피한 사유 시 4주(28일) 조기투여 기준
    public static final int BMD_FOLLOWUP_INTERVAL_DAYS = DenosumabRuleEngine.DXA_FOLLOWUP_INTERVAL_DAYS; // 골밀도 추적검사 원칙 1년(365일)
    public static final int BMD_EARLY_WINDOW_DAYS = DenosumabRuleEngine.EARLY_WINDOW_DAYS;         // 불가피한 조기 검사 4주(28일) 이내 기준
    public static final int POST_DENOSUMAB_EVAL_DAYS = DenosumabRuleEngine.DENOSUMAB_INTERVAL_DAYS; // 마지막 데노수맙 투여일로부터 6개월 경과 기준

    public enum EventType {
        DXA_SCAN,
        DENOSUMAB_INJECTION,
        OTHER_THERAPY
    }

    public record TherapyLogEntry(
            EventType eventType,
            LocalDate eventDate,
            String drugName,
            boolean earlyReasonNoted,
            String notes
    ) {}

    public record ScheduleCheckResult(
            LocalDate currentScanDate,
            Long daysSincePreviousScan,
            Long daysSinceLastDenosumab,
            boolean followupIntervalCompliant,
            boolean postDenosumabTimingCompliant,
            LocalDate recommendedNextDenosumabDate,
            LocalDate earliestRecommendedNextScanDate,
            List<String> claimRiskAlerts,
            List<String> scheduleNotes
    ) {}

    public ScheduleCheckResult evaluateScanSchedule(
            LocalDate currentScanDate,
            List<TherapyLogEntry> historyLogs
    ) {
        Objects.requireNonNull(currentScanDate, "currentScanDate must not be null");
        List<TherapyLogEntry> logs = historyLogs == null ? List.of() : historyLogs;

        List<String> alerts = new ArrayList<>();
        List<String> notes = new ArrayList<>();

        TherapyLogEntry prevScan = logs.stream()
                .filter(l -> l.eventType() == EventType.DXA_SCAN && l.eventDate() != null)
                .filter(l -> l.eventDate().isBefore(currentScanDate))
                .max(Comparator.comparing(TherapyLogEntry::eventDate))
                .orElse(null);

        TherapyLogEntry lastDenosumab = logs.stream()
                .filter(l -> l.eventType() == EventType.DENOSUMAB_INJECTION && l.eventDate() != null)
                .filter(l -> !l.eventDate().isAfter(currentScanDate))
                .max(Comparator.comparing(TherapyLogEntry::eventDate))
                .orElse(null);

        Long daysSincePrevScan = null;
        boolean scanIntervalOk = true;

        if (prevScan != null) {
            daysSincePrevScan = ChronoUnit.DAYS.between(prevScan.eventDate(), currentScanDate);
            if (daysSincePrevScan < BMD_FOLLOWUP_INTERVAL_DAYS) {
                long daysEarly = BMD_FOLLOWUP_INTERVAL_DAYS - daysSincePrevScan;
                if (daysEarly <= BMD_EARLY_WINDOW_DAYS) {
                    // The reason must be documented on the CURRENT scan, not on the previous one.
                    boolean currentReasonNoted = logs.stream()
                            .anyMatch(l -> l.eventType() == EventType.DXA_SCAN
                                    && currentScanDate.equals(l.eventDate())
                                    && l.earlyReasonNoted());
                    if (!currentReasonNoted) {
                        scanIntervalOk = false;
                        alerts.add(String.format(
                                "골밀도 추적검사가 이전 검사(%s)보다 %d일 조기(%d일 경과) 시행되었습니다. 4주 이내 조기검사 사유가 진료기록지에 기재되었는지 확인하세요.",
                                prevScan.eventDate(), daysEarly, daysSincePrevScan
                        ));
                    } else {
                        notes.add(String.format(
                                "골밀도 추적검사가 %d일 경과 시점에 시행되었습니다(조기검사 사유 기재 확인).",
                                daysSincePrevScan
                        ));
                    }
                } else {
                    scanIntervalOk = false;
                    alerts.add(String.format(
                            "골밀도 추적검사 간격(%d일)이 1년(365일) 미만이며 4주 조기 허용 범위를 초과했습니다. 급여 인정 여부를 확인하세요.",
                            daysSincePrevScan
                    ));
                }
            } else if (daysSincePrevScan > BMD_FOLLOWUP_INTERVAL_DAYS + 30) {
                notes.add(String.format(
                        "이전 골밀도 검사로부터 %d일 경과했습니다. 1년 초과 시 초치료 기준 적용 및 호전 상태 유지 여부를 점검하세요.",
                        daysSincePrevScan
                ));
            }
        }

        Long daysSinceDenosumab = null;
        boolean postDenosumabOk = true;

        if (lastDenosumab != null) {
            daysSinceDenosumab = ChronoUnit.DAYS.between(lastDenosumab.eventDate(), currentScanDate);
            if (daysSinceDenosumab < POST_DENOSUMAB_EVAL_DAYS) {
                postDenosumabOk = false;
                alerts.add(String.format(
                        "마지막 데노수맙 투여일(%s)로부터 %d일 경과했습니다. 효과 판정을 위한 추적검사는 마지막 투여일로부터 6개월(180일) 경과 시점이 원칙입니다.",
                        lastDenosumab.eventDate(), daysSinceDenosumab
                ));
            }
        }

        LocalDate nextDenosumab = lastDenosumab != null
                ? lastDenosumab.eventDate().plusDays(DENOSUMAB_INTERVAL_DAYS)
                : currentScanDate.plusDays(DENOSUMAB_INTERVAL_DAYS);

        LocalDate earliestNextScan = currentScanDate.plusDays(BMD_FOLLOWUP_INTERVAL_DAYS);
        if (lastDenosumab != null) {
            LocalDate sixMonthsAfterLastShot = lastDenosumab.eventDate().plusDays(POST_DENOSUMAB_EVAL_DAYS);
            if (sixMonthsAfterLastShot.isAfter(earliestNextScan)) {
                earliestNextScan = sixMonthsAfterLastShot;
            }
        }

        return new ScheduleCheckResult(
                currentScanDate,
                daysSincePrevScan,
                daysSinceDenosumab,
                scanIntervalOk,
                postDenosumabOk,
                nextDenosumab,
                earliestNextScan,
                alerts,
                notes
        );
    }

    public List<String> validateDenosumabInjectionInterval(
            LocalDate previousInjectionDate,
            LocalDate currentInjectionDate,
            boolean earlyReasonNoted
    ) {
        List<String> issues = new ArrayList<>();
        if (previousInjectionDate == null || currentInjectionDate == null) {
            return issues;
        }

        long intervalDays = ChronoUnit.DAYS.between(previousInjectionDate, currentInjectionDate);
        if (intervalDays < DENOSUMAB_INTERVAL_DAYS) {
            long earlyDays = DENOSUMAB_INTERVAL_DAYS - intervalDays;
            if (earlyDays > DENOSUMAB_EARLY_WINDOW_DAYS) {
                issues.add(String.format(
                        "데노수맙 투여 간격(%d일)이 180일 미만이며 허용 조기투여 범위(%d일)를 초과했습니다.",
                        intervalDays, DENOSUMAB_EARLY_WINDOW_DAYS
                ));
            } else if (!earlyReasonNoted) {
                issues.add(String.format(
                        "데노수맙이 %d일 조기 투여(%d일 간격)되었습니다. 불가피한 사유 기재 여부를 확인하세요.",
                        earlyDays, intervalDays
                ));
            }
        }
        return issues;
    }
}
