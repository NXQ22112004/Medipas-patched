package vn.medipass.backend.domain;

public enum ShareStatus {
    QR_READY,
    WAITING_FOR_PATIENT,
    ACTIVE,
    REVOKED,
    EXPIRED,
    QR_EXPIRED
}
