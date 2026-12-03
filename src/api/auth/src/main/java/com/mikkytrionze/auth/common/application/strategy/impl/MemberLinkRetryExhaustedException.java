package com.mikkytrionze.auth.common.application.strategy.impl;

/** Raised when a member-created event cannot be linked within its bounded retry policy. */
public class MemberLinkRetryExhaustedException extends RuntimeException {
    public MemberLinkRetryExhaustedException(String message) {
        super(message);
    }
}
