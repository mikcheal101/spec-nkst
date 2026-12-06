package com.mikkytrionze.auth.user.api;

import com.mikkytrionze.auth.roles.application.service.EffectivePermissionService;
import com.mikkytrionze.auth.user.api.response.PermissionsResponse;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/me")
@RequiredArgsConstructor
public class MeController {
    private final EffectivePermissionService effectivePermissionService;
    private final UserRepository userRepository;

    @GetMapping("/permissions")
    public ResponseEntity<PermissionsResponse> permissions(Authentication authentication) {
        String username = authentication.getName();
        User user = userRepository.findByUsername(username).orElseThrow();
        Set<String> permissions = effectivePermissionService.resolve(username);
        return ResponseEntity.ok(new PermissionsResponse(
                String.valueOf(user.getId()),
                user.getPermissionEpoch(),
                user.getRoles().stream().map(r -> r.getName().name()).toList(),
                permissions
        ));
    }
}
