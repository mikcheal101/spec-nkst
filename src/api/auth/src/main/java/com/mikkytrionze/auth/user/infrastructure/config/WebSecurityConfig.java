package com.mikkytrionze.auth.user.infrastructure.config;

import com.mikkytrionze.auth.user.infrastructure.security.AuthEntryPoint;
import com.mikkytrionze.auth.user.infrastructure.security.AuthTokenFilter;
import com.mikkytrionze.auth.user.infrastructure.security.InternalServiceTokenFilter;
import com.mikkytrionze.auth.user.infrastructure.security.MetricsScrapeAuthFilter;
import com.mikkytrionze.auth.user.infrastructure.security.SecurityStateFilter;
import com.mikkytrionze.auth.common.infrastructure.observability.RequestTimingFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class WebSecurityConfig {

    private final AuthEntryPoint authEntryPoint;
    private final AuthTokenFilter authTokenFilter;
    private final SecurityStateFilter securityStateFilter;
    private final InternalServiceTokenFilter internalServiceTokenFilter;
    private final MetricsScrapeAuthFilter metricsScrapeAuthFilter;
    private final RequestTimingFilter requestTimingFilter;
    private final CorsProperties corsProperties;

    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration authenticationConfiguration) throws Exception {
        return authenticationConfiguration.getAuthenticationManager();
    }

    @Bean
    public static PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(corsProperties.getAllowedOrigins());
        // PATCH is allow-listed for the Manage Users status endpoint only; any new PATCH route must force a review of this list.
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity httpSecurity) throws Exception {
        return httpSecurity
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .exceptionHandling(exceptionHandling ->
                        exceptionHandling.authenticationEntryPoint(authEntryPoint))
                .sessionManagement(sessionManagement ->
                        sessionManagement.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorizeHttpRequests ->
                        authorizeHttpRequests
                                .requestMatchers("/api/v1/auth/first-login/**",
                                        "/api/v1/auth/onboarding/**",
                                        "/internal/**")
                                .permitAll()
                                .requestMatchers("/api/v1/auth/**", "/api/v1/roles/**")
                                .permitAll()
                                .anyRequest()
                                .authenticated())
                .addFilterBefore(requestTimingFilter, UsernamePasswordAuthenticationFilter.class)
                // Order matters: AuthTokenFilter proves token authenticity and claim shape,
                // then SecurityStateFilter applies the authoritative DB-state gate.
                .addFilterBefore(internalServiceTokenFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(authTokenFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(metricsScrapeAuthFilter, AuthTokenFilter.class)
                .addFilterAfter(securityStateFilter, AuthTokenFilter.class)
                .build();
    }
}
