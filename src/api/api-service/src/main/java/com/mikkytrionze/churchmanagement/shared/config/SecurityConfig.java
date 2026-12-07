package com.mikkytrionze.churchmanagement.shared.config;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import com.mikkytrionze.churchmanagement.shared.security.JwtAuthFilter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private CorsProperties corsProperties;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity httpSecurity, JwtAuthFilter jwtAuthFilter,
                                                   com.mikkytrionze.churchmanagement.shared.security.RateLimitFilter rateLimitFilter,
                                                   com.mikkytrionze.churchmanagement.shared.security.MetricsScrapeAuthFilter metricsScrapeAuthFilter) throws Exception {
        return httpSecurity
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, e) -> {
                            // T044 scoped branch: profile-contract 401 UNAUTHENTICATED
                            // envelope for /members/me/profile/** only.
                            if (com.mikkytrionze.churchmanagement.member.api.MemberProfileErrorEnvelope.isProfilePath(req.getRequestURI())) {
                                writeProfileError(req, res, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required");
                            } else {
                                writeError(req, res, HttpStatus.UNAUTHORIZED, "AUTH_UNAUTHORIZED", "Authentication required");
                            }
                        })
                        .accessDeniedHandler((req, res, e) -> writeError(req, res, HttpStatus.FORBIDDEN, "AUTHZ_FORBIDDEN", "Access denied")))
                .authorizeHttpRequests(auth -> auth
                        // 019 verification surface (V1/V2 now, V3/V4/V5 with T054): permitAll
                        // so the controllers emit the contract error envelope (status/error/
                        // message/requestId with exact codes like UNAUTHENTICATED) instead of
                        // the generic entry-point body. Every handler still denies anonymous
                        // principals fail-closed with 401 UNAUTHENTICATED before any logic.
                        .requestMatchers("/api/v1/members/me/verification/**",
                                "/api/v1/members/verification/**").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(metricsScrapeAuthFilter, JwtAuthFilter.class)
                .build();
    }

    private void writeProfileError(jakarta.servlet.http.HttpServletRequest req, jakarta.servlet.http.HttpServletResponse res, HttpStatus status, String code, String message) throws java.io.IOException {
        String corr = req.getHeader("X-Correlation-ID");
        if (corr == null || corr.isBlank()) corr = UUID.randomUUID().toString();
        res.setStatus(status.value());
        res.setContentType("application/json");
        res.setHeader("X-Correlation-ID", corr);
        res.getWriter().write(objectMapper.writeValueAsString(
                com.mikkytrionze.churchmanagement.member.api.MemberProfileErrorEnvelope.body(
                        status.value(), code, message, corr, null, null)));
    }

    private void writeError(jakarta.servlet.http.HttpServletRequest req, jakarta.servlet.http.HttpServletResponse res, HttpStatus status, String code, String message) throws java.io.IOException {
        String corr = req.getHeader("X-Correlation-ID");
        if (corr == null || corr.isBlank()) corr = UUID.randomUUID().toString();
        res.setStatus(status.value());
        res.setContentType("application/json");
        res.setHeader("X-Correlation-ID", corr);
        ErrorResponse body = ErrorResponse.builder().timestamp(Instant.now()).status(status.value()).error(status.getReasonPhrase()).code(code).message(message).path(req.getRequestURI()).correlationId(corr).build();
        res.getWriter().write(objectMapper.writeValueAsString(body));
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration corsConfiguration = new CorsConfiguration();
        corsConfiguration.setAllowedOrigins(configuredOrigins());
        corsConfiguration.setAllowedMethods(List.of("GET", "POST", "OPTIONS", "PUT", "DELETE", "PATCH"));
        corsConfiguration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "X-Correlation-ID"));
        corsConfiguration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource urlBasedCorsConfigurationSource = new UrlBasedCorsConfigurationSource();
        urlBasedCorsConfigurationSource.registerCorsConfiguration("/**", corsConfiguration);
        return urlBasedCorsConfigurationSource;
    }

    private List<String> configuredOrigins() {
        return corsProperties == null ? List.of() : corsProperties.getAllowedOrigins();
    }
}
