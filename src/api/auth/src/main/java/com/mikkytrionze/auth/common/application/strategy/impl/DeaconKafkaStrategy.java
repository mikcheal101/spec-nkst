package com.mikkytrionze.auth.common.application.strategy.impl;

import org.springframework.stereotype.Component;

import com.mikkytrionze.auth.common.application.strategy.KafkaEventStrategy;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.service.RoleService;
import com.mikkytrionze.auth.user.application.service.PendingRoleGrantService;
import com.mikkytrionze.auth.user.application.service.UserService;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.service.UserLookupService;
import com.mikkytrionze.deacon.application.dto.DeaconCreatedEvent;
import com.mikkytrionze.role.application.dto.ERole;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class DeaconKafkaStrategy implements KafkaEventStrategy<DeaconCreatedEvent> {
    private final UserService userService;
    private final UserLookupService userLookupService;
    private final RoleService roleService;
    private final PendingRoleGrantService pendingRoleGrantService;

    @Override
    public void process(DeaconCreatedEvent event) {
        // Member id only: the event object renders the user-id linkage triple (HYG-US3-LEAK-006).
        log.info("Processing deacon created event for member {}", event.getMemberId());

        User user = userLookupService.findByUserId(event.getUserId());

        if (user == null) {
            // The member may have no linked login yet. Persist a grant only when the event is
            // activating; a non-activating event must never create a deferred role.
            if (Boolean.TRUE.equals(event.getActivate())) {
                pendingRoleGrantService.defer(event.getMemberId(), ERole.DEACON);
                log.warn("Deferred DEACON grant for accountless memberId {}",
                        event.getMemberId());
            } else {
                log.info("Ignoring non-activating DEACON event for accountless memberId {}",
                        event.getMemberId());
            }
            return;
        }

        Role role = roleService.findByName(ERole.DEACON).orElse(null);
        if (role == null) {
            log.warn("Role: {} not found!", ERole.DEACON.name());
            return;
        }

        if (event.getActivate()) {
            user.getRoles().add(role);
        } else {
            user.getRoles().removeIf(userRole -> userRole.getId().equals(role.getId()));
        }
        userService.updateObject(user);
    }

    @Override
    public boolean supports(Class<?> clazz) {
        return DeaconCreatedEvent.class.equals(clazz);
    }
}
