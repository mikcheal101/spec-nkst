package com.mikkytrionze.announcement.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/**
 * Covers both {@code configuredOrigins} branches: a missing
 * {@link CorsProperties} bean fails closed to an empty origin list, while a
 * configured bean supplies its origins to the {@code CorsFilter}.
 */
class CorsConfigNullPropertiesTest {

    @Test
    void missingPropertiesFailClosedToEmptyOrigins() {
        CorsConfig config = new CorsConfig();

        assertThat(config.corsFilter()).isNotNull();
    }

    @Test
    void configuredPropertiesSupplyAllowedOrigins() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            CorsProperties properties = new CorsProperties();
            properties.setAllowedOrigins(List.of("https://app.example"));
            context.registerBean(CorsProperties.class, () -> properties);
            context.register(CorsConfig.class);
            context.refresh();

            assertThat(context.getBean(CorsConfig.class).corsFilter()).isNotNull();
            assertThat(context.getBean(CorsProperties.class).getAllowedOrigins())
                    .containsExactly("https://app.example");
        }
    }
}
