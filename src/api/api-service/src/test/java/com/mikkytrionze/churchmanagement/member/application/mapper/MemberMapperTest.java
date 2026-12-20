package com.mikkytrionze.churchmanagement.member.application.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.application.dto.MemberDTO;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class MemberMapperTest {

    @Test
    void shouldMapMemberToDTO() {
        BaptismRecord baptismRecord = BaptismRecord.builder()
                .id(1L)
                .dateOfBaptism(LocalDate.now())
                .worshipCenter("Main Center")
                .build();

        Member member = Member.builder()
                .id(1L)
                .firstName("John")
                .middleName("Doe")
                .lastName("Smith")
                .emailAddress("john@example.com")
                .tel("1234567890")
                .gender(Gender.MALE)
                .isBaptised(true)
                .baptismRecord(baptismRecord)
                .build();

        MemberDTO dto = MemberMapper.toDTO(member);

        assertNotNull(dto);
        assertEquals(1L, dto.getId());
        assertEquals("John", dto.getFirstName());
        assertEquals("Doe", dto.getMiddleName());
        assertEquals("Smith", dto.getLastName());
        assertEquals("john@example.com", dto.getEmailAddress());
        assertEquals("1234567890", dto.getTel());
        assertEquals("MALE", dto.getGender());
        assertTrue(dto.getIsBaptised());
        assertNotNull(dto.getBaptismRecordDTO());
    }

    @Test
    void shouldMapMemberToResponse() {
        BaptismRecord baptismRecord = BaptismRecord.builder()
                .id(1L)
                .dateOfBaptism(LocalDate.now())
                .worshipCenter("Main Center")
                .build();

        Member member = Member.builder()
                .id(1L)
                .firstName("John")
                .middleName("Doe")
                .lastName("Smith")
                .emailAddress("john@example.com")
                .tel("1234567890")
                .gender(Gender.MALE)
                .isBaptised(true)
                .baptismRecord(baptismRecord)
                .build();

        MemberResponse response = MemberMapper.toResponse(member);

        assertNotNull(response);
        assertEquals(1L, response.getId());
        assertEquals("John", response.getFirstName());
        assertEquals("Doe", response.getMiddleName());
        assertEquals("Smith", response.getLastName());
        assertEquals("john@example.com", response.getEmailAddress());
        assertEquals("1234567890", response.getTel());
        assertEquals("MALE", response.getGender());
        assertTrue(response.isBaptised());
        assertNotNull(response.getBaptismRecord());
    }

    @Test
    void shouldReturnNullWhenInputIsNull() {
        assertNull(MemberMapper.toDTO(null));
        assertNull(MemberMapper.toResponse(null));
    }

    @Test
    void shouldInstantiateMapper() {
        assertNotNull(new MemberMapper());
    }
}
