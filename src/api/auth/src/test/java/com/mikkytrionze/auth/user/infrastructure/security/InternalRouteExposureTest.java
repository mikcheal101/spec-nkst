package com.mikkytrionze.auth.user.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class InternalRouteExposureTest {

    @Test
    void theDirectoryRouteIsSubjectToTheInternalServiceTokenFilter() {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter("token");

        assertThat(filter.shouldNotFilter(new MockHttpServletRequest(
                "GET", "/internal/v1/users/7/directory-profile"))).isFalse();
        assertThat(filter.shouldNotFilter(new MockHttpServletRequest(
                "GET", "/api/v1/users"))).isTrue();
        assertThat(filter.shouldNotFilter(new MockHttpServletRequest(
                "GET", "/internal/v1/users/../credentials/provision"))).isFalse();
    }

    @Test
    void nginxKeepsTheInternalPrefixUnrouted() throws Exception {
        String nginx = Files.readString(Path.of("..", "..", "web", "nginx.conf"));

        assertThat(nginx).contains("location /internal/");
        assertThat(nginx).containsPattern("location /internal/\\s*\\{\\s*return 404;");
    }
}
