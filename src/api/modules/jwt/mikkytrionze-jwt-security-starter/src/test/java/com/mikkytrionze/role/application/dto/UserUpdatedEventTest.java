package com.mikkytrionze.role.application.dto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UserUpdatedEventTest {

    @Test
    void builder_createsInstance() {
        UserUpdatedEvent event = UserUpdatedEvent.builder()
                .memberId(1L)
                .userId(20L)
                .build();

        assertEquals(1L, event.getMemberId());
        assertEquals(20L, event.getUserId());
    }

    @Test
    void noArgsConstructor_createsEmptyInstance() {
        UserUpdatedEvent event = new UserUpdatedEvent();

        assertNull(event.getMemberId());
        assertNull(event.getUserId());
    }

    @Test
    void allArgsConstructor_setsAllFields() {
        UserUpdatedEvent event = new UserUpdatedEvent(42L, 99L);

        assertEquals(42L, event.getMemberId());
        assertEquals(99L, event.getUserId());
    }

    @Test
    void toBuilder_createsCopy() {
        UserUpdatedEvent original = UserUpdatedEvent.builder()
                .memberId(1L)
                .userId(20L)
                .build();

        UserUpdatedEvent copy = original.toBuilder()
                .memberId(2L)
                .build();

        assertEquals(2L, copy.getMemberId());
        assertEquals(20L, copy.getUserId());
    }
}
