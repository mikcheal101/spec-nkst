package com.mikkytrionze.churchAdmin.application.dto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChurchAdminUpdatedEventTest {

    @Test
    void builder_createsInstance() {
        ChurchAdminUpdatedEvent event = ChurchAdminUpdatedEvent.builder()
                .eventId("55")
                .memberId(1L)
                .churchId(10L)
                .activate(true)
                .build();

        assertEquals("55", event.getEventId());
        assertEquals(1L, event.getMemberId());
        assertEquals(10L, event.getChurchId());
        assertTrue(event.getActivate());
    }

    @Test
    void builder_defaultActivateIsFalse() {
        ChurchAdminUpdatedEvent event = ChurchAdminUpdatedEvent.builder()
                .memberId(1L)
                .churchId(10L)
                .build();

        assertFalse(event.getActivate());
    }

    @Test
    void noArgsConstructor_createsEmptyInstance() {
        ChurchAdminUpdatedEvent event = new ChurchAdminUpdatedEvent();

        assertNull(event.getEventId());
        assertNull(event.getMemberId());
        assertNull(event.getChurchId());
        assertFalse(event.getActivate());
    }

    @Test
    void allArgsConstructor_setsAllFields() {
        ChurchAdminUpdatedEvent event = new ChurchAdminUpdatedEvent(42L, 99L, true);

        assertNull(event.getEventId());
        assertEquals(42L, event.getMemberId());
        assertEquals(99L, event.getChurchId());
        assertTrue(event.getActivate());
    }

    @Test
    void toBuilder_createsCopy() {
        ChurchAdminUpdatedEvent original = ChurchAdminUpdatedEvent.builder()
                .eventId("55")
                .memberId(1L)
                .churchId(10L)
                .activate(true)
                .build();

        ChurchAdminUpdatedEvent copy = original.toBuilder()
                .activate(false)
                .build();

        assertEquals("55", copy.getEventId());
        assertEquals(1L, copy.getMemberId());
        assertEquals(10L, copy.getChurchId());
        assertFalse(copy.getActivate());
    }
}
