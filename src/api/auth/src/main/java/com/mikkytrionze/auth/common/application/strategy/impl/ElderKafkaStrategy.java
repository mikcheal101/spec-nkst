package com.mikkytrionze.auth.common.application.strategy.impl;

import org.springframework.stereotype.Component;

import com.mikkytrionze.auth.common.application.strategy.KafkaEventStrategy;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.service.RoleService;
import com.mikkytrionze.auth.user.application.service.PendingRoleGrantService;
import com.mikkytrionze.auth.user.application.service.UserService;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.service.UserLookupService;
import com.mikkytrionze.elder.application.dto.ElderCreatedEvent;
import com.mikkytrionze.role.application.dto.ERole;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class ElderKafkaStrategy implements KafkaEventStrategy<ElderCreatedEvent> {

    private final UserService userService;
    private final UserLookupService userLookupService;
    private final RoleService roleService;
    private final PendingRoleGrantService pendingRoleGrantService;

    @Override
    public void process(ElderCreatedEvent event) {
        // Member id only: the event object renders the user-id linkage triple (HYG-US3-LEAK-006).
        log.info("Processing elder created event for member {}", event.getMemberId());

        User user = userLookupService.findByUserId(event.getUserId());
        Role role = roleService.findByName(ERole.ELDER).orElse(null);

        if (user == null) {
            // The member may have no linked login yet. Persist a grant only when the event is
            // activating; a non-activating event must never create a deferred role.
            if (Boolean.TRUE.equals(event.getActivate())) {
                pendingRoleGrantService.defer(event.getMemberId(), ERole.ELDER);
                log.warn("Deferred ELDER grant for accountless memberId {}",
                        event.getMemberId());
            } else {
                log.info("Ignoring non-activating ELDER event for accountless memberId {}",
                        event.getMemberId());
            }
            return;
        }

        if (role == null) {
            log.warn("Role: {} not found!", ERole.ELDER.name());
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
        return ElderCreatedEvent.class.equals(clazz);
    }
}
