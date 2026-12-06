package com.mikkytrionze.announcement.api.request;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.FutureOrPresent;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

/** T031 — HYG-CONV-002 proof: update and create share one temporal constraint. */
class UpdateAnnouncementRequestTest {

    @Test
    void expiresAtUsesFutureOrPresent() throws Exception {
        Field field = UpdateAnnouncementRequest.class.getDeclaredField("expiresAt");

        assertThat(field.getAnnotation(FutureOrPresent.class)).isNotNull();
        assertThat(field.getAnnotation(Future.class)).isNull();
    }

    @Test
    void createExpiresAtUsesFutureOrPresent() throws Exception {
        Field field = CreateAnnouncementRequest.class.getDeclaredField("expiresAt");

        assertThat(field.getAnnotation(FutureOrPresent.class)).isNotNull();
    }
}
