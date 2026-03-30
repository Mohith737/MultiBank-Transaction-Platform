package com.boot41.cardplatform.exception;

public class InsufficientRewardPointsException extends RuntimeException {
    public InsufficientRewardPointsException(String message) {
        super(message);
    }
}
