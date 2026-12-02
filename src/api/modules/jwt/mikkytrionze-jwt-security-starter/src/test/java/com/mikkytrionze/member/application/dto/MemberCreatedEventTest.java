package com.mikkytrionze.member.application.dto;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MemberCreatedEventTest {

    @Test
    void builder_createsInstance() {
        MemberCreatedEvent event = MemberCreatedEvent.builder()
                .memberId(1L)
                .username("john")
                .password("secret")
                .roles(List.of("MEMBER_BAPTISED"))
                .build();

        assertEquals(1L, event.getMemberId());
        assertEquals("john", event.getUsername());
        assertEquals("secret", event.getPassword());
        assertEquals(List.of("MEMBER_BAPTISED"), event.getRoles());
    }

    @Test
    void noArgsConstructor_createsEmptyInstance() {
        MemberCreatedEvent event = new MemberCreatedEvent();

        assertNull(event.getMemberId());
        assertNull(event.getUsername());
        assertNull(event.getPassword());
        assertNull(event.getRoles());
    }

    @Test
    void allArgsConstructor_setsAllFields() {
        MemberCreatedEvent event = new MemberCreatedEvent(
                42L, "jane", "pwd", List.of("PASTOR", "ELDER"));

        assertEquals(42L, event.getMemberId());
        assertEquals("jane", event.getUsername());
        assertEquals("pwd", event.getPassword());
        assertEquals(List.of("PASTOR", "ELDER"), event.getRoles());
    }
}
