package com.boot41.cardplatform.entity.dispute;

public enum DisputeStatus {
    WAITING_STRIPE_DISPUTE,
    PENDING_EVIDENCE,
    EVIDENCE_SUBMITTED,
    UNDER_REVIEW,
    WON,
    LOST,
    CLOSED
}
