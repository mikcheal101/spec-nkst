package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service-token-guarded read-only identity projection used by api-service's account-only
 * directory. Returns only directory-safe fields; never roles, permissions, credential state, or
 * account-administration status.
 */
@Service
@RequiredArgsConstructor
public class UserDirectoryService {

    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public DirectoryProfile find(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        return new DirectoryProfile(user.getId(), user.getUsername(), user.getFullName(),
                user.getEmail(), user.getPhoneNumber());
    }

    public record DirectoryProfile(Long userId, String username, String fullName,
                                   String email, String phoneNumber) {
    }
}
