package com.mikkytrionze.churchmanagement.member.domain.enums;

/**
 * Permitted tier transition operations. The backend owns this vocabulary.
 * No client bypasses it.
 */
public enum TierOperation {
    UPGRADE_TO_STANDARD,
    APPROVE_TO_VERIFIED,
    SUSPEND,
    DOWNGRADE,
    REVOKE,
    REINSTATE
}
