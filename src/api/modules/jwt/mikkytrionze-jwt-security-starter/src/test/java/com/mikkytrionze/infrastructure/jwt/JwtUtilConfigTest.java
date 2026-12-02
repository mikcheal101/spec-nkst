package com.mikkytrionze.infrastructure.jwt;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class JwtUtilConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JwtUtilConfig.class));

    @Test
    void whenJwtSecretNotSet_beanIsNotCreated() {
        runner.run(ctx -> assertThat(ctx).doesNotHaveBean(JwtUtil.class));
    }

    @Test
    void whenJwtSecretSet_beanIsCreated() {
        runner.withPropertyValues("jwt.secret=myTestSecretKeyThatIsLongEnoughForHmacSha256!!")
                .run(ctx -> {
                    assertThat(ctx).hasSingleBean(JwtUtil.class);
                    assertThat(ctx.getBean(JwtUtil.class)).isNotNull();
                });
    }

    @Test
    void whenJwtSecretSet_generatesValidTokens() {
        runner.withPropertyValues("jwt.secret=myTestSecretKeyThatIsLongEnoughForHmacSha256!!",
                        "jwt.expiration=60000")
                .run(ctx -> {
                    JwtUtil jwtUtil = ctx.getBean(JwtUtil.class);
                    String token = jwtUtil.generateToken("test-user");
                    assertThat(jwtUtil.validateJwt(token)).isTrue();
                    assertThat(jwtUtil.getUsernameFromToken(token)).isEqualTo("test-user");
                });
    }

    @Test
    void whenCustomExpirationSet_propertiesAreBound() {
        runner.withPropertyValues(
                        "jwt.secret=myTestSecretKeyThatIsLongEnoughForHmacSha256!!",
                        "jwt.expiration=5000",
                        "jwt.refreshExpiration=9999999")
                .run(ctx -> {
                    JwtProperties props = ctx.getBean(JwtProperties.class);
                    assertThat(props.getExpiration()).isEqualTo(5000);
                    assertThat(props.getRefreshExpiration()).isEqualTo(9999999);
                });
    }
}
