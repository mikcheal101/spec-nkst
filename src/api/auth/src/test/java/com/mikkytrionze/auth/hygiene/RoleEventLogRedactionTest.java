package com.mikkytrionze.auth.hygiene;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.mikkytrionze.auth.common.application.service.KafkaEventHandler;
import com.mikkytrionze.auth.common.infrastructure.messaging.kafka.KafkaEventConsumer;
import com.mikkytrionze.auth.roles.domain.service.RoleService;
import com.mikkytrionze.auth.user.application.service.PendingRoleGrantService;
import com.mikkytrionze.auth.user.application.service.UserService;
import com.mikkytrionze.auth.user.domain.service.UserLookupService;
import com.mikkytrionze.auth.common.application.strategy.impl.DeaconKafkaStrategy;
import com.mikkytrionze.auth.common.application.strategy.impl.ElderKafkaStrategy;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.role.application.dto.ERole;
import com.mikkytrionze.churchAdmin.application.dto.ChurchAdminUpdatedEvent;
import com.mikkytrionze.deacon.application.dto.DeaconCreatedEvent;
import com.mikkytrionze.elder.application.dto.ElderCreatedEvent;
import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import com.mikkytrionze.member.application.dto.MemberDeletedEvent;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T032 negative tests for HYG-US3-LEAK-006: role-event consumption must log the
 * idempotency event id plus member id only, never user-id linkage or event payloads.
 */
@ExtendWith(MockitoExtension.class)
class RoleEventLogRedactionTest {

    @Mock
    private KafkaEventHandler kafkaEventHandler;
    @Mock
    private UserService userService;
    @Mock
    private UserLookupService userLookupService;
    @Mock
    private RoleService roleService;
    @Mock
    private PendingRoleGrantService pendingRoleGrantService;

    @InjectMocks
    private KafkaEventConsumer kafkaEventConsumer;
    @InjectMocks
    private DeaconKafkaStrategy deaconKafkaStrategy;
    @InjectMocks
    private ElderKafkaStrategy elderKafkaStrategy;

    private ListAppender<ILoggingEvent> attached;
    private Logger logger;

    @AfterEach
    void detach() {
        if (logger != null && attached != null) {
            logger.detachAppender(attached);
        }
        logger = null;
        attached = null;
    }

    @Test
    void consumerLogsContainEventIdAndMemberIdButNoUserLinkage() {
        attach(KafkaEventConsumer.class);

        MemberCreatedEvent created = MemberCreatedEvent.builder()
                .eventId("evt-11").memberId(678L).username("sensitive-user")
                .password("secret-pass").roles(List.of("MEMBER_UNBAPTISED")).build();
        MemberDeletedEvent deleted = MemberDeletedEvent.builder()
                .eventId("evt-12").memberId(678L).userId(12345L).username("sensitive-user").build();
        ChurchAdminUpdatedEvent admin = ChurchAdminUpdatedEvent.builder()
                .eventId("evt-13").memberId(678L).churchId(9L).activate(true).build();
        DeaconCreatedEvent deacon = DeaconCreatedEvent.builder()
                .userId(12345L).deaconId(3L).memberId(678L).activate(true).build();
        ElderCreatedEvent elder = ElderCreatedEvent.builder()
                .userId(12345L).elderId(4L).memberId(678L).activate(true).build();

        kafkaEventConsumer.consumeMemberCreatedEvent(created);
        kafkaEventConsumer.consumeMemberDeletedEvent(deleted);
        kafkaEventConsumer.consumeChurchAdminUpdatedEvent(admin);
        kafkaEventConsumer.consumeDeaconCreatedEvent(deacon);
        kafkaEventConsumer.consumeElderCreatedEvent(elder);

        String logs = capturedLogs();
        assertFalse(logs.contains("12345"), "captured logs leaked the user id");
        assertFalse(logs.contains("sensitive-user"), "captured logs leaked the username");
        assertFalse(logs.contains("secret-pass"), "captured logs leaked credential material");
        assertTrue(logs.contains("678"), "captured logs must keep the member id for traceability");
        assertTrue(logs.contains("evt-11"), "captured logs must keep the idempotency event id");
        verify(kafkaEventHandler).handleEvent(created);
        verify(kafkaEventHandler).handleEvent(deleted);
        verify(kafkaEventHandler).handleEvent(admin);
        verify(kafkaEventHandler).handleEvent(deacon);
        verify(kafkaEventHandler).handleEvent(elder);
    }

    @Test
    void deaconStrategyDefersGrantLoggingMemberIdOnly() {
        attach(DeaconKafkaStrategy.class);
        DeaconCreatedEvent event = DeaconCreatedEvent.builder()
                .userId(12345L).deaconId(3L).memberId(678L).activate(true).build();
        when(userLookupService.findByUserId(12345L)).thenReturn(null);

        deaconKafkaStrategy.process(event);

        verify(pendingRoleGrantService).defer(678L, ERole.DEACON);
        String logs = capturedLogs();
        assertFalse(logs.contains("12345"), "captured logs leaked the user id");
        assertTrue(logs.contains("678"), "captured logs must keep the member id for traceability");
    }

    @Test
    void elderStrategyDefersGrantLoggingMemberIdOnly() {
        attach(ElderKafkaStrategy.class);
        ElderCreatedEvent event = ElderCreatedEvent.builder()
                .userId(12345L).elderId(4L).memberId(678L).activate(true).build();
        when(userLookupService.findByUserId(12345L)).thenReturn(null);
        when(roleService.findByName(ERole.ELDER)).thenReturn(Optional.empty());

        elderKafkaStrategy.process(event);

        verify(pendingRoleGrantService).defer(678L, ERole.ELDER);
        String logs = capturedLogs();
        assertFalse(logs.contains("12345"), "captured logs leaked the user id");
        assertTrue(logs.contains("678"), "captured logs must keep the member id for traceability");
    }

    @Test
    void deaconStrategyAppliesGrantWithoutLoggingUserLinkage() {
        attach(DeaconKafkaStrategy.class);
        DeaconCreatedEvent event = DeaconCreatedEvent.builder()
                .userId(12345L).deaconId(3L).memberId(678L).activate(true).build();
        User user = User.builder().id(12345L).username("linked-user").build();
        Role role = Role.builder().name(ERole.DEACON).build();
        role.setId(7L);
        when(userLookupService.findByUserId(12345L)).thenReturn(user);
        when(roleService.findByName(ERole.DEACON)).thenReturn(Optional.of(role));

        deaconKafkaStrategy.process(event);

        verify(userService).updateObject(user);
        String logs = capturedLogs();
        assertFalse(logs.contains("12345"), "captured logs leaked the user id");
        assertTrue(logs.contains("678"), "captured logs must keep the member id for traceability");
    }

    private void attach(Class<?> loggedClass) {
        logger = (Logger) LoggerFactory.getLogger(loggedClass);
        attached = new ListAppender<>();
        attached.start();
        logger.addAppender(attached);
    }

    private String capturedLogs() {
        return attached.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.joining("\n"));
    }
}
