package com.mikkytrionze.auth.user.api;

import com.mikkytrionze.auth.user.application.service.UserDirectoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Private, service-token-guarded directory lookup for the api-service read-only profile of an
 * administrator account that has no member row. Nginx never routes {@code /internal/**}.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/v1/users")
public class InternalUserDirectoryController {

    private final UserDirectoryService userDirectoryService;

    @GetMapping("/{userId}/directory-profile")
    public ResponseEntity<UserDirectoryService.DirectoryProfile> directoryProfile(
            @PathVariable("userId") Long userId) {
        return ResponseEntity.ok(userDirectoryService.find(userId));
    }
}
