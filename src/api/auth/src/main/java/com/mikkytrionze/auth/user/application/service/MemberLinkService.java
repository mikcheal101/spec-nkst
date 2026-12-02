package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.user.domain.gateway.UserEventPublisher;
import com.mikkytrionze.auth.user.domain.model.MemberUserLink;
import com.mikkytrionze.auth.user.domain.repository.MemberUserLinkRepository;
import com.mikkytrionze.role.application.dto.UserUpdatedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * The single publisher of {@code user-updated}. Idempotent per {@code (memberId, userId)}:
 * a repeat reports {@code replayed = true} without publishing again.
 */
@Service
@RequiredArgsConstructor
public class MemberLinkService {

    private final MemberUserLinkRepository repository;
    private final UserEventPublisher userEventPublisher;

    @Transactional
    public LinkResult link(Long memberId, Long userId) {
        if (repository.existsByMemberIdAndUserId(memberId, userId)) {
            return new LinkResult(userId, memberId, true, true);
        }
        try {
            repository.saveAndFlush(MemberUserLink.builder()
                    .memberId(memberId)
                    .userId(userId)
                    .linkedAt(Instant.now())
                    .build());
        } catch (DataIntegrityViolationException alreadyLinked) {
            return new LinkResult(userId, memberId, true, true);
        }
        userEventPublisher.publishUserUpdatedEvent(UserUpdatedEvent.builder()
                .memberId(memberId)
                .userId(userId)
                .build());
        return new LinkResult(userId, memberId, true, false);
    }

    public record LinkResult(Long userId, Long memberId, boolean linked, boolean replayed) {
    }
}
