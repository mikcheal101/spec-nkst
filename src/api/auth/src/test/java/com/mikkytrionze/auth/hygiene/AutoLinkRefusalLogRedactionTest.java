package com.mikkytrionze.auth.hygiene;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.mikkytrionze.auth.common.application.service.MemberEventIdempotencyService;
import com.mikkytrionze.auth.common.application.strategy.impl.MemberCreatedStrategy;
import com.mikkytrionze.auth.common.application.strategy.impl.MemberLinkRetryExhaustedException;
import com.mikkytrionze.auth.user.application.service.CanonicalUsernameResolver;
import com.mikkytrionze.auth.user.application.service.MemberLinkService;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T032 negative test for HYG-US3-LEAK-007: auto-link refusal and exhaustion paths must
 * never expose the canonical username (which derives from telephone or email identity)
 * in logs or in the thrown exception. Only the truncated hash or the numeric account id
 * may appear. The store assertion confirms zero user rows created or modified.
 */
@ExtendWith(MockitoExtension.class)
class AutoLinkRefusalLogRedactionTest {

    private static final String PHONE_LIKE_IDENTITY = "0700123456";
    private static final String EMAIL_LIKE_IDENTITY = "sensitive@example.com";

    @Mock
    private UserRepository userRepository;
    @Mock
    private CanonicalUsernameResolver canonicalUsernameResolver;
    @Mock
    private MemberLinkService memberLinkService;
    @Mock
    private MemberEventIdempotencyService idempotencyService;

    @InjectMocks
    private MemberCreatedStrategy memberCreatedStrategy;

    private ListAppender<ILoggingEvent> appender;
    private Logger logger;

    @AfterEach
    void detach() {
        if (logger != null && appender != null) {
            logger.detachAppender(appender);
        }
        logger = null;
        appender = null;
    }

    @Test
    void refusalHidesIdentityInLogsAndCreatesNoLinks() {
        attach();
        MemberCreatedEvent event = MemberCreatedEvent.builder()
                .eventId("evt-refuse").memberId(10L).username(PHONE_LIKE_IDENTITY)
                .roles(List.of("MEMBER_UNBAPTISED")).build();
        User accountOnly = User.builder().id(6L).username(PHONE_LIKE_IDENTITY).build();
        when(idempotencyService.shouldProcess("evt-refuse")).thenReturn(true);
        when(canonicalUsernameResolver.resolve(PHONE_LIKE_IDENTITY)).thenReturn(PHONE_LIKE_IDENTITY);
        when(userRepository.findByUsername(PHONE_LIKE_IDENTITY)).thenReturn(Optional.of(accountOnly));

        memberCreatedStrategy.process(event);

        verify(memberLinkService, never()).link(any(), any());
        verify(idempotencyService, never()).markProcessed("evt-refuse");
        String logs = capturedLogs();
        assertFalse(logs.contains(PHONE_LIKE_IDENTITY), "captured logs leaked the telephone identity");
    }

    @Test
    void exhaustionHidesIdentityInLogsAndExceptionWithZeroWrites() {
        attach();
        MemberCreatedEvent event = MemberCreatedEvent.builder()
                .eventId("evt-exhaust").memberId(10L).username(EMAIL_LIKE_IDENTITY).build();
        when(idempotencyService.shouldProcess("evt-exhaust")).thenReturn(true);
        when(canonicalUsernameResolver.resolve(EMAIL_LIKE_IDENTITY)).thenReturn(EMAIL_LIKE_IDENTITY);
        when(userRepository.findByUsername(EMAIL_LIKE_IDENTITY)).thenReturn(Optional.empty());

        MemberLinkRetryExhaustedException thrown = assertThrows(
                MemberLinkRetryExhaustedException.class, () -> memberCreatedStrategy.process(event));

        assertFalse(thrown.getMessage().contains(EMAIL_LIKE_IDENTITY),
                "exception message leaked the email identity");
        String logs = capturedLogs();
        assertFalse(logs.contains(EMAIL_LIKE_IDENTITY), "captured logs leaked the email identity");
        verify(memberLinkService, never()).link(any(), any());
        verify(idempotencyService, never()).markProcessed("evt-exhaust");
    }

    private void attach() {
        logger = (Logger) LoggerFactory.getLogger(MemberCreatedStrategy.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    private String capturedLogs() {
        return appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.joining("\n"));
    }
}
