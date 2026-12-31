package hris.hrms.payroll.domain;

import hris.hrms.common.exception.ConflictException;

/**
 * State machine eksplisit terpisah untuk {@code payroll_period} dan {@code payroll_run} ({@code C-04}).
 */
public final class PayrollStateMachine {

    private PayrollStateMachine() {
    }

    public sealed interface PeriodState permits PeriodState.Open, PeriodState.CutOff, PeriodState.Locked, PeriodState.Closed {
        record Open() implements PeriodState {}
        record CutOff() implements PeriodState {}
        record Locked() implements PeriodState {}
        record Closed() implements PeriodState {}

        static PeriodState from(String status) {
            return switch (status) {
                case "OPEN" -> new Open();
                case "CUT_OFF" -> new CutOff();
                case "LOCKED" -> new Locked();
                case "CLOSED" -> new Closed();
                default -> throw new IllegalStateException("Status payroll_period tidak dikenal: " + status);
            };
        }
    }

    public sealed interface RunState permits RunState.Draft, RunState.Calculated, RunState.Locked, RunState.Paid, RunState.Closed, RunState.Cancelled {
        record Draft() implements RunState {}
        record Calculated() implements RunState {}
        record Locked() implements RunState {}
        record Paid() implements RunState {}
        record Closed() implements RunState {}
        record Cancelled() implements RunState {}

        static RunState from(String status) {
            return switch (status) {
                case "DRAFT" -> new Draft();
                case "CALCULATED" -> new Calculated();
                case "LOCKED" -> new Locked();
                case "PAID" -> new Paid();
                case "CLOSED" -> new Closed();
                case "CANCELLED" -> new Cancelled();
                default -> throw new IllegalStateException("Status payroll_run tidak dikenal: " + status);
            };
        }
    }

    /**
     * Memvalidasi dan mengembalikan status target untuk {@code payroll_period}.
     * Guardrail: periode {@code CLOSED} bersifat final/immutable dan tidak dapat dibuka kembali.
     *
     * @param currentStatus status periode saat ini
     * @param targetStatus  status tujuan
     * @return status tujuan jika transisi sah
     * @throws ConflictException jika transisi melanggar aturan state machine periode
     */
    public static String transitionPeriod(String currentStatus, String targetStatus) {
        PeriodState current = PeriodState.from(currentStatus);
        return switch (current) {
            case PeriodState.Open ignored -> switch (targetStatus) {
                case "CUT_OFF", "LOCKED" -> targetStatus;
                default -> throw invalidPeriodTransition(currentStatus, targetStatus);
            };
            case PeriodState.CutOff ignored -> switch (targetStatus) {
                case "LOCKED", "OPEN" -> targetStatus;
                default -> throw invalidPeriodTransition(currentStatus, targetStatus);
            };
            case PeriodState.Locked ignored -> switch (targetStatus) {
                case "CLOSED", "OPEN" -> targetStatus;
                default -> throw invalidPeriodTransition(currentStatus, targetStatus);
            };
            case PeriodState.Closed ignored -> throw new ConflictException(
                    "PERIOD_CLOSED", "Periode payroll yang sudah CLOSED tidak dapat diubah.");
        };
    }

    /**
     * Memvalidasi dan mengembalikan status target untuk {@code payroll_run}.
     * Guardrail: run {@code LOCKED} hanya boleh {@code PAID} atau {@code CALCULATED} (via REOPEN resmi);
     * run {@code CLOSED} dan {@code CANCELLED} bersifat final (koreksi wajib via {@code payroll_adjustment}).
     *
     * @param currentStatus status run saat ini
     * @param targetStatus  status tujuan
     * @return status tujuan jika transisi sah
     * @throws ConflictException jika transisi melanggar aturan state machine payroll run
     */
    public static String transitionRun(String currentStatus, String targetStatus) {
        RunState current = RunState.from(currentStatus);
        return switch (current) {
            case RunState.Draft ignored -> switch (targetStatus) {
                case "CALCULATED", "CANCELLED" -> targetStatus;
                default -> throw invalidRunTransition(currentStatus, targetStatus);
            };
            case RunState.Calculated ignored -> switch (targetStatus) {
                case "CALCULATED", "LOCKED", "CANCELLED" -> targetStatus;
                default -> throw invalidRunTransition(currentStatus, targetStatus);
            };
            case RunState.Locked ignored -> switch (targetStatus) {
                case "PAID", "CALCULATED" -> targetStatus;
                default -> throw invalidRunTransition(currentStatus, targetStatus);
            };
            case RunState.Paid ignored -> switch (targetStatus) {
                case "CLOSED" -> targetStatus;
                default -> throw invalidRunTransition(currentStatus, targetStatus);
            };
            case RunState.Closed ignored -> throw new ConflictException(
                    "RUN_CLOSED", "Payroll run yang sudah CLOSED bersifat immutable.");
            case RunState.Cancelled ignored -> throw new ConflictException(
                    "RUN_CANCELLED", "Payroll run yang sudah CANCELLED tidak dapat diproses.");
        };
    }

    private static ConflictException invalidPeriodTransition(String from, String to) {
        return new ConflictException("INVALID_PERIOD_TRANSITION",
                "Transisi status payroll_period tidak valid: " + from + " -> " + to);
    }

    private static ConflictException invalidRunTransition(String from, String to) {
        return new ConflictException("INVALID_RUN_TRANSITION",
                "Transisi status payroll_run tidak valid: " + from + " -> " + to);
    }
}
