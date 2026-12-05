package com.mikkytrionze.auth.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

/**
 * T060/T068 — the internal directory projection returns only directory-safe identity fields and
 * never roles, permissions, credential state, or account-administration status.
 */
@ExtendWith(MockitoExtension.class)
class UserDirectoryServiceTest {

    @Mock private UserRepository userRepository;

    @InjectMocks private UserDirectoryService service;

    @Test
    void returnsOnlyTheAllowListedIdentityFields() {
        User user = User.builder()
                .id(7L)
                .username("admin-a")
                .password("bcrypt-hash")
                .fullName("Ada Admin")
                .email("ada@example.test")
                .phoneNumber("08000000001")
                .build();
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));

        UserDirectoryService.DirectoryProfile profile = service.find(7L);

        assertThat(profile.userId()).isEqualTo(7L);
        assertThat(profile.username()).isEqualTo("admin-a");
        assertThat(profile.fullName()).isEqualTo("Ada Admin");
        assertThat(profile.email()).isEqualTo("ada@example.test");
        assertThat(profile.phoneNumber()).isEqualTo("08000000001");
        // The record has exactly the five allow-listed components; no roles/permissions/status.
        assertThat(UserDirectoryService.DirectoryProfile.class.getRecordComponents())
                .extracting(java.lang.reflect.RecordComponent::getName)
                .containsExactly("userId", "username", "fullName", "email", "phoneNumber");
    }

    @Test
    void unknownUserIsANonDisclosingNotFound() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.find(99L))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(exception.getCode()).isEqualTo("USER_NOT_FOUND");
                    assertThat(exception.getMessage()).isEqualTo("User not found");
                });
    }
}
