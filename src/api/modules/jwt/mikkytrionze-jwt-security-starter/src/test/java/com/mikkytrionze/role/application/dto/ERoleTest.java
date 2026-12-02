package com.mikkytrionze.role.application.dto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ERoleTest {

    @Test
    void allValuesExist() {
        assertEquals(8, ERole.values().length);
    }

    @Test
    void valueOf_validName() {
        assertEquals(ERole.SUPER_ADMIN, ERole.valueOf("SUPER_ADMIN"));
        assertEquals(ERole.CHURCH_ADMIN, ERole.valueOf("CHURCH_ADMIN"));
        assertEquals(ERole.PASTOR, ERole.valueOf("PASTOR"));
        assertEquals(ERole.ELDER, ERole.valueOf("ELDER"));
        assertEquals(ERole.DEACON, ERole.valueOf("DEACON"));
        assertEquals(ERole.TREASURER, ERole.valueOf("TREASURER"));
        assertEquals(ERole.MEMBER_BAPTISED, ERole.valueOf("MEMBER_BAPTISED"));
        assertEquals(ERole.MEMBER_UNBAPTISED, ERole.valueOf("MEMBER_UNBAPTISED"));
    }

    @Test
    void valueOf_invalidName_throwsException() {
        assertThrows(IllegalArgumentException.class, () -> ERole.valueOf("INVALID"));
    }
}
