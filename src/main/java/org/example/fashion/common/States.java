package org.example.fashion.common;

public final class States {
    private States() {}

    public enum Run { READY, RUNNING, WAITING_CONFIRMATION, FAILED, COMPLETED }
    public enum Import { PENDING, SUCCESS, FAILED }
    public enum Index { PENDING, ACTIVE, INACTIVE, FAILED }
    public enum Call { RUNNING, SUCCESS, FAILED }
    public enum Version { DRAFT, PENDING_REVIEW, RETURNED, APPROVED }
    public enum Review { PENDING, CONFIRMED, RETURNED }
    public enum Issue { OPEN, RESOLVED }
    public enum Check { PENDING, PASS, FAIL, NEED_INFO }
    public enum Submission { PENDING, SUCCESS, FAILED }
    public enum Mapping { PREVIEW, MISSING, SKIPPED, CONFLICT, COMPLETED }
    public enum Feedback { OPEN, PENDING_REVIEW, APPROVED, RETURNED }
    public enum Outcome { PASS, FAIL }
}
