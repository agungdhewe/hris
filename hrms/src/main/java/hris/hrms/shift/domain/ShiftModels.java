package hris.hrms.shift.domain;

import java.time.LocalDate;
import java.time.LocalTime;

public record ShiftModels() {

    public record ShiftRow(
            long id,
            long tenantId,
            Long companyId,
            String shiftCode,
            String name,
            LocalTime startTime,
            LocalTime endTime,
            boolean crossDay,
            boolean irregular,
            int breakMinutes,
            LocalTime scheduledBreakStart,
            LocalTime scheduledBreakEnd,
            String breakMode,
            String graceMode,
            Integer inWindowMinutes,
            Integer outWindowMinutes,
            Integer lateGraceMinutes,
            Integer earlyLeaveGraceMinutes,
            boolean active,
            int version
    ) {}

    public record ShiftAssignmentRow(
            long id,
            long tenantId,
            long employmentId,
            long siteId,
            LocalDate workDate,
            Long shiftId,
            boolean dayOff,
            String source,
            int version,
            LocalTime startTime,
            LocalTime endTime,
            boolean crossDay
    ) {}

    public record ShiftPatternRow(
            long id,
            long tenantId,
            Long companyId,
            String patternCode,
            String name,
            int cycleDays,
            boolean active
    ) {}
}
