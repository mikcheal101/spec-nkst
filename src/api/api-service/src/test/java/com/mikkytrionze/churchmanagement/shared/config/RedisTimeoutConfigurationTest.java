package com.mikkytrionze.churchmanagement.shared.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Proves the Redis thread-safety bounds declared in {@code application.properties} reach the
 * real Lettuce client configuration instead of staying wishful comments: the shared command
 * timeout that bounds one fail-closed auth check, the connect timeout that bounds a half-open
 * TCP connect (Lettuce's own default is 10 s), and the much shorter budget of the fail-open
 * rate limiter.
 */
class RedisTimeoutConfigurationTest {

    @Test
    void applicationPropertiesBoundLettuceCommandAndConnectTimeouts() throws IOException {
        Properties application = loadApplicationProperties();

        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataRedisAutoConfiguration.class))
                .withPropertyValues(redisSettings(application))
                .run(context -> {
                    LettuceConnectionFactory lettuce = context.getBean(LettuceConnectionFactory.class);
                    Duration commandTimeout = lettuce.getClientConfiguration().getCommandTimeout();
                    Duration connectTimeout = lettuce.getClientConfiguration().getClientOptions()
                            .orElseThrow().getSocketOptions().getConnectTimeout();

                    assertEquals(Duration.ofSeconds(2), commandTimeout,
                            "spring.data.redis.timeout must bound one fail-closed auth command");
                    assertEquals(Duration.ofSeconds(1), connectTimeout,
                            "spring.data.redis.connect-timeout must bound a half-open connect");
                });

        long rateLimitBudgetMs = Long.parseLong(required(application, "app.rate-limit.redis-timeout-ms"));
        assertTrue(rateLimitBudgetMs > 0 && rateLimitBudgetMs <= 500,
                "the fail-open rate limiter must not wait a full command timeout: " + rateLimitBudgetMs + "ms");
    }

    private static Properties loadApplicationProperties() throws IOException {
        // The test resources ship their own application.properties, so the service's main file
        // is located from the filesystem instead of the classpath.
        Path mainProperties = locateApplicationProperties();
        Properties application = new Properties();
        try (InputStream in = Files.newInputStream(mainProperties)) {
            application.load(in);
        }
        return application;
    }

    private static Path locateApplicationProperties() {
        Path current = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        while (current != null) {
            Path direct = current.resolve("src/main/resources/application.properties");
            if (Files.exists(direct)) {
                return direct;
            }
            Path fromRepositoryRoot = current.resolve("src/api/api-service/src/main/resources/application.properties");
            if (Files.exists(fromRepositoryRoot)) {
                return fromRepositoryRoot;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("could not locate the api-service application.properties");
    }

    private static String[] redisSettings(Properties application) {
        return application.stringPropertyNames().stream()
                .filter(name -> name.startsWith("spring.data.redis."))
                .map(name -> name + "=" + application.getProperty(name))
                .toArray(String[]::new);
    }

    private static String required(Properties application, String name) {
        String value = application.getProperty(name);
        assertNotNull(value, () -> name + " must be declared in application.properties");
        return value;
    }
}
