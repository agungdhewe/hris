package hris.hrms.shift.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public record ShiftDtos() {

    public record CreateShiftRequest(
            Long companyId,
            @NotBlank @Size(max = 40) String shiftCode,
            @NotBlank @Size(max = 120) String name,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            boolean irregular,
            @Min(0) int breakMinutes,
            LocalTime scheduledBreakStart,
            LocalTime scheduledBreakEnd,
            String breakMode,
            String graceMode,
            Integer inWindowMinutes,
            Integer outWindowMinutes,
            Integer lateGraceMinutes,
            Integer earlyLeaveGraceMinutes
    ) {}

    public record CreateShiftPatternDetailRequest(
            @Min(1) int dayNo,
            Long shiftId,
            boolean dayOff
    ) {}

    public record CreateShiftPatternRequest(
            Long companyId,
            @NotBlank @Size(max = 40) String patternCode,
            @NotBlank @Size(max = 120) String name,
            @Min(1) int cycleDays,
            @NotNull List<CreateShiftPatternDetailRequest> details
    ) {}

    public record CreateShiftAssignmentRequest(
            @NotNull Long employmentId,
            @NotNull Long siteId,
            @NotNull LocalDate workDate,
            Long shiftId,
            boolean dayOff,
            String source
    ) {}

    public record ImportPreviewRow(
            int lineNumber,
            String employeeCode,
            Long employmentId,
            Long siteId,
            LocalDate workDate,
            Long shiftId,
            boolean dayOff,
            String error
    ) {}

    public record ImportPreviewResponse(
            int totalRows,
            int errorCount,
            List<ImportPreviewRow> rows
    ) {}
}
