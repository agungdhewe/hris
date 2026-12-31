package hris.hrms.leave.domain;

import hris.hrms.common.exception.ConflictException;

/**
 * State Machine eksplisit untuk transisi status pengajuan cuti/izin (GEMINI.md §2.4).
 */
public final class LeaveStateMachine {

    private LeaveStateMachine() {
    }

    public sealed interface LeaveStatus permits Draft, Pending, NeedRevision, Approved, Rejected, Cancelled, Expired {
        String code();
    }

    public record Draft() implements LeaveStatus { @Override public String code() { return "DRAFT"; } }
    public record Pending() implements LeaveStatus { @Override public String code() { return "PENDING"; } }
    public record NeedRevision() implements LeaveStatus { @Override public String code() { return "NEED_REVISION"; } }
    public record Approved() implements LeaveStatus { @Override public String code() { return "APPROVED"; } }
    public record Rejected() implements LeaveStatus { @Override public String code() { return "REJECTED"; } }
    public record Cancelled() implements LeaveStatus { @Override public String code() { return "CANCELLED"; } }
    public record Expired() implements LeaveStatus { @Override public String code() { return "EXPIRED"; } }

    public enum Trigger {
        SUBMIT,
        APPROVE_FINAL,
        REQUEST_REVISION,
        RESUBMIT,
        REJECT,
        CANCEL,
        EXPIRE_REVISION
    }

    /**
     * Memetakan kode status string dari database menjadi state sealed {@link LeaveStatus}.
     *
     * @param code kode status (mis. {@code DRAFT}, {@code PENDING}, {@code NEED_REVISION})
     * @return instance {@link LeaveStatus} yang sesuai
     * @throws IllegalArgumentException jika kode status tidak dikenali
     */
    public static LeaveStatus fromCode(String code) {
        return switch (code) {
            case "DRAFT" -> new Draft();
            case "PENDING" -> new Pending();
            case "NEED_REVISION" -> new NeedRevision();
            case "APPROVED" -> new Approved();
            case "REJECTED" -> new Rejected();
            case "CANCELLED" -> new Cancelled();
            case "EXPIRED" -> new Expired();
            default -> throw new IllegalArgumentException("Status cuti tidak dikenal: " + code);
        };
    }

    /**
     * Mengevaluasi transisi status pengajuan cuti secara exhaustif.
     * Guardrail: status terminal ({@code REJECTED}, {@code CANCELLED}, {@code EXPIRED}) tidak dapat ditransisikan lagi.
     *
     * @param current status pengajuan saat ini
     * @param trigger aksi pemicu transisi
     * @return status baru setelah transisi valid
     * @throws ConflictException jika transisi tidak diizinkan oleh state machine
     */
    public static LeaveStatus transition(LeaveStatus current, Trigger trigger) {
        return switch (current) {
            case Draft d -> switch (trigger) {
                case SUBMIT -> new Pending();
                case CANCEL -> new Cancelled();
                default -> throw invalid(current, trigger);
            };
            case Pending p -> switch (trigger) {
                case APPROVE_FINAL -> new Approved();
                case REQUEST_REVISION -> new NeedRevision();
                case REJECT -> new Rejected();
                case CANCEL -> new Cancelled();
                default -> throw invalid(current, trigger);
            };
            case NeedRevision nr -> switch (trigger) {
                case RESUBMIT -> new Pending();
                case EXPIRE_REVISION -> new Expired();
                case CANCEL -> new Cancelled();
                default -> throw invalid(current, trigger);
            };
            case Approved a -> switch (trigger) {
                case CANCEL -> new Cancelled();
                default -> throw invalid(current, trigger);
            };
            case Rejected r -> throw invalid(current, trigger);
            case Cancelled c -> throw invalid(current, trigger);
            case Expired e -> throw invalid(current, trigger);
        };
    }

    private static ConflictException invalid(LeaveStatus current, Trigger trigger) {
        return new ConflictException("INVALID_STATE_TRANSITION",
                "Transisi tidak diizinkan dari " + current.code() + " dengan aksi " + trigger.name());
    }
}
