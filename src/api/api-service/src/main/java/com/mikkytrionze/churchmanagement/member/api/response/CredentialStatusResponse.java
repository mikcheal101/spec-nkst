package com.mikkytrionze.churchmanagement.member.api.response;

/** Retry response: reports status only, never plaintext. */
public record CredentialStatusResponse(Long memberId, Long userId, String credentialStatus) {
}
