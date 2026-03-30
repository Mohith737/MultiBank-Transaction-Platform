package com.boot41.cardplatform.service.dispute;

import com.boot41.cardplatform.entity.dispute.DisputeResolution;
import com.boot41.cardplatform.entity.dispute.DisputeStatus;

public final class DisputeStatusMapper {

    private DisputeStatusMapper() {
    }

    public static DisputeStatus fromStripeStatus(String stripeStatus) {
        if (stripeStatus == null || stripeStatus.isBlank()) {
            return DisputeStatus.WAITING_STRIPE_DISPUTE;
        }

        return switch (stripeStatus) {
            case "needs_response", "warning_needs_response" -> DisputeStatus.PENDING_EVIDENCE;
            case "under_review", "warning_under_review" -> DisputeStatus.UNDER_REVIEW;
            case "won" -> DisputeStatus.WON;
            case "lost" -> DisputeStatus.LOST;
            case "closed" -> DisputeStatus.CLOSED;
            default -> DisputeStatus.UNDER_REVIEW;
        };
    }

    public static DisputeResolution resolutionFor(DisputeStatus status) {
        return switch (status) {
            case WON -> DisputeResolution.WON;
            case LOST -> DisputeResolution.LOST;
            case CLOSED -> DisputeResolution.CLOSED;
            default -> null;
        };
    }
}
