package com.mikkytrionze.infrastructure.jwt;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@EnableConfigurationProperties(JwtProperties.class)
@ConditionalOnProperty("jwt.secret")
@ConditionalOnClass(name = "org.springframework.boot.autoconfigure.AutoConfiguration")
public class JwtUtilConfig {

    @Bean
    @ConditionalOnMissingBean
    public JwtUtil jwtUtil(JwtProperties props) {
        return new JwtUtil(props);
    }
}
