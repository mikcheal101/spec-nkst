package com.mikkytrionze.auth.user.api;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.api.request.ProvisionUserRequest;
import com.mikkytrionze.auth.user.api.request.SetDirectPermissionsBody;
import com.mikkytrionze.auth.user.api.request.SetStatusBody;
import com.mikkytrionze.auth.user.api.request.StepUpTokenBody;
import com.mikkytrionze.auth.user.application.service.UserGovernanceService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.role.application.dto.ERole;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserGovernanceController {
    private final UserGovernanceService userGovernanceService;

    @GetMapping
    @PreAuthorize("hasAuthority('MEMBERS:READ') or hasAuthority('MEMBERS:VIEW') or hasAuthority('can_view_members') or hasAuthority('SETTINGS:READ') or hasAuthority('can_read_settings')")
    public ResponseEntity<List<UserGovernanceService.ManagedUserResponse>> listUsers() {
        return ResponseEntity.ok(userGovernanceService.listUsers());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('MEMBERS:READ') or hasAuthority('MEMBERS:VIEW') or hasAuthority('can_view_members') or hasAuthority('SETTINGS:READ') or hasAuthority('can_read_settings')")
    public ResponseEntity<UserGovernanceService.ManagedUserResponse> getUser(@PathVariable Long id) {
        return ResponseEntity.ok(userGovernanceService.getUser(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('MEMBERS:CREATE') or hasAuthority('can_create_members') or hasAuthority('SETTINGS:UPDATE') or hasAuthority('can_update_settings')")
    public ResponseEntity<UserGovernanceService.ManagedUserResponse> provisionUser(@Valid @RequestBody ProvisionUserRequest body) {
        String username = body.getUsername();
        String password = body.getPassword();
        AccountStatus status = parseAccountStatus(body.getStatus());
        Set<ERole> roles = parseRoles(body.getRoles());
        return ResponseEntity.ok(userGovernanceService.provisionUser(username, password, roles, status));
    }

    @PostMapping("/{id}/credential/reset")
    @PreAuthorize("hasAuthority('MEMBERS:UPDATE') or hasAuthority('can_update_members') or hasAuthority('SETTINGS:UPDATE') or hasAuthority('can_update_settings')")
    public ResponseEntity<UserGovernanceService.CredentialResetResponse> resetCredential(
            @PathVariable Long id, @Valid @RequestBody(required = false) StepUpTokenBody body) {
        return ResponseEntity.ok(userGovernanceService.resetCredential(id,
                body == null ? null : body.getStepUpToken()));
    }

    @PostMapping("/{id}/roles/{role}")
    @PreAuthorize("hasAuthority('ROLES:UPDATE') or hasAuthority('can_update_roles')")
    public ResponseEntity<Void> assignRole(@PathVariable Long id, @PathVariable ERole role, @Valid @RequestBody(required = false) StepUpTokenBody body) {
        userGovernanceService.assignRole(id, role, body == null ? null : body.getStepUpToken());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/roles/{role}")
    @PreAuthorize("hasAuthority('ROLES:UPDATE') or hasAuthority('can_update_roles')")
    public ResponseEntity<Void> revokeRole(@PathVariable Long id, @PathVariable ERole role, @Valid @RequestBody(required = false) StepUpTokenBody body) {
        userGovernanceService.revokeRole(id, role, body == null ? null : body.getStepUpToken());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/status")
    // Status changes are super-admin governance, not member administration: a CHURCH_ADMIN
    // holds MEMBERS:UPDATE but must never suspend/reactivate another account. The service also
    // re-checks the target role so the endpoint cannot be widened by a permission change alone.
    @PreAuthorize("hasAuthority('ROLES:UPDATE') or hasAuthority('can_update_roles') or hasAuthority('SETTINGS:UPDATE') or hasAuthority('can_update_settings')")
    public ResponseEntity<Void> setStatus(@PathVariable Long id, @Valid @RequestBody SetStatusBody body) {
        AccountStatus status = parseAccountStatusStrict(body.getStatus());
        userGovernanceService.setAccountStatus(id, status, body.getStepUpToken());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/permissions")
    @PreAuthorize("hasAuthority('PERMISSIONS:UPDATE') or hasAuthority('can_update_permissions')")
    public ResponseEntity<Void> setDirectPermissions(@PathVariable Long id, @Valid @RequestBody SetDirectPermissionsBody body) {
        Set<String> keys = body.getPermissions() == null
                ? Set.of()
                : body.getPermissions().stream().map(String::valueOf).collect(Collectors.toSet());
        boolean policyEnabled = Boolean.parseBoolean(body.getPolicyEnabled());
        // Preserve the previous String.valueOf(null) -> "null" coercion exactly: the step-up
        // guard maps "null" to STEP_UP_INVALID while Java null maps to STEP_UP_REQUIRED.
        // Changing the coercion would change the denial code (FR-010).
        userGovernanceService.setDirectPermissions(id, keys, policyEnabled, String.valueOf(body.getStepUpToken()));
        return ResponseEntity.noContent().build();
    }

    private static AccountStatus parseAccountStatus(String statusRaw) {
        try {
            return statusRaw == null || statusRaw.isBlank() ? AccountStatus.ACTIVE : AccountStatus.valueOf(statusRaw);
        } catch (RuntimeException invalid) {
            throw currentInvalidValueFailure();
        }
    }

    private static Set<ERole> parseRoles(List<String> rolesRaw) {
        try {
            return rolesRaw == null ? Set.of()
                    : rolesRaw.stream().map(String::valueOf).map(ERole::valueOf).collect(Collectors.toSet());
        } catch (RuntimeException invalid) {
            throw currentInvalidValueFailure();
        }
    }

    private static AccountStatus parseAccountStatusStrict(String statusRaw) {
        try {
            return AccountStatus.valueOf(statusRaw);
        } catch (RuntimeException invalid) {
            throw currentInvalidValueFailure();
        }
    }

    /**
     * Invalid enum values reach no handler in {@code GlobalExceptionHandler} today, so the
     * generic handler answers {@code 500 INTERNAL_ERROR} with message
     * {@code An unexpected error occurred}. This mapping reproduces that exact shape
     * explicitly instead of relying on the fall-through (HYG-CONV-010). Normalizing
     * invalid values to {@code 400} is a contract change that needs owner approval and is
     * recorded as a follow-up, not made here (FR-010).
     */
    private static ApiException currentInvalidValueFailure() {
        return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred");
    }
}
