package com.mikkytrionze.churchmanagement.church.application.mapper;

import static org.junit.jupiter.api.Assertions.*;

import com.mikkytrionze.churchmanagement.church.application.dto.ChurchDTO;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.pastor.domain.model.Pastor;
import com.mikkytrionze.churchmanagement.pastor.domain.model.PastorRole;

import java.util.List;

import org.junit.jupiter.api.Test;

class ChurchMapperTest {

    
    @Test
    void shouldMapChurchToDTO() {
        Church church = Church.builder()
                .id(1L)
                .name("Main Church")
                .address("123 Main St")
                .build();

        ChurchDTO dto = ChurchMapper.toDTO(church, true);

        assertNotNull(dto);
        assertEquals(1L, dto.getId());
        assertEquals("Main Church", dto.getName());
        assertEquals("123 Main St", dto.getAddress());
    }

    @Test
    void shouldMapChurchToResponse() {
        Church church = Church.builder()
                .id(1L)
                .name("Main Church")
                .address("123 Main St")
                .build();

        ChurchResponse response = ChurchMapper.toResponse(church);

        assertNotNull(response);
        assertEquals(1L, response.getId());
        assertEquals("Main Church", response.getName());
        assertEquals("123 Main St", response.getAddress());
    }

    @Test
    void shouldReturnNullWhenChurchIsNull() {
        assertNull(ChurchMapper.toDTO(null, false));
        assertNull(ChurchMapper.toResponse(null));
    }

    @Test
    void shouldMapChurchWithParentAndPastors() {
        Church parent = Church.builder()
                .id(2L)
                .name("Parent Church")
                .build();

        PastorRole pastorRole = PastorRole.builder().name("Lead Pastor").build();

        Member member = Member.builder()
                .firstName("John")
                .lastName("Doe")
                .build();

        Pastor pastor = Pastor.builder()
                .id(1L)
                .member(member)
                .pastorRole(pastorRole)
                .build();

        Church church = Church.builder()
                .id(1L)
                .name("Main Church")
                .address("123 Main St")
                .parentChurch(parent)
                .pastors(List.of(pastor))
                .build();

        ChurchDTO dto = ChurchMapper.toDTO(church, true);
        assertNotNull(dto);
        assertNotNull(dto.getParentChurch());
        assertEquals("Parent Church", dto.getParentChurch().getName());
        assertNotNull(dto.getPastors());
        assertEquals(1, dto.getPastors().size());

        ChurchResponse response = ChurchMapper.toResponse(church);
        assertNotNull(response);
        assertNotNull(response.getParentChurch());
        assertNotNull(response.getPastors());
    }

    @Test
    void shouldMapEmptyPastorsSet() {
        Church church = Church.builder()
                .id(1L)
                .name("Church")
                .pastors(List.of())
                .build();

        ChurchDTO dto = ChurchMapper.toDTO(church, true);
        assertNotNull(dto.getPastors());
        assertTrue(dto.getPastors().isEmpty());
    }

    @Test
    void shouldMapPastorWithNullRole() {
        Member member = Member.builder()
                .firstName("John")
                .lastName("Doe")
                .tel("123")
                .build();
        Pastor pastor = new Pastor();
        pastor.setId(1L);
        pastor.setMember(member);
        pastor.setPastorRole(null);

        Church church = Church.builder()
                .id(1L)
                .name("Church")
                .pastors(List.of(pastor))
                .build();

        ChurchDTO dto = ChurchMapper.toDTO(church, true);
        assertNotNull(dto.getPastors());
        assertEquals(1, dto.getPastors().size());
        assertNull(dto.getPastors().stream().toList().getFirst().getPastorRoleDTO());
    }

    @Test
    void shouldHandleNullPastorsSet() {
        Church church = Church.builder()
                        .id(1L)
                        .name("Church")
                        .build();

        ChurchDTO dto = ChurchMapper.toDTO(church, true);
        assertNotNull(dto);
        assertTrue(dto.getPastors().isEmpty());
    }

    @Test
    void shouldInstantiateMapper() {
        assertNotNull(new ChurchMapper());
    }

    @Test
    void shouldSkipChildrenWhenFetchChildrenIsFalse() {
        PastorRole pastorRole = PastorRole.builder().name("Lead Pastor").build();
        Member member = Member.builder()
                .firstName("John")
                .lastName("Doe")
                .tel("123")
                .build();
        Pastor pastor = Pastor.builder()
                .id(1L)
                .member(member)
                .pastorRole(pastorRole)
                .build();

        Church child = Church.builder()
                .id(2L)
                .name("Child Church")
                .build();

        Church church = Church.builder()
                .id(1L)
                .name("Main Church")
                .subChurches(List.of(child))
                .pastors(List.of(pastor))
                .build();

        ChurchDTO dto = ChurchMapper.toDTO(church, false);

        assertNotNull(dto);
        assertTrue(dto.getSubChurches().isEmpty());
        assertTrue(dto.getPastors().isEmpty());
    }

    @Test
    void shouldMapChurchToDTOWithSubChurches() {
        Church child = Church.builder()
                .id(2L)
                .name("Child Church")
                .build();

        Church church = Church.builder()
                .id(1L)
                .name("Main Church")
                .subChurches(List.of(child))
                .build();

        ChurchDTO dto = ChurchMapper.toDTO(church, true);

        assertNotNull(dto);
        assertEquals(1, dto.getSubChurches().size());
        assertEquals("Child Church", dto.getSubChurches().getFirst().getName());
    }

    @Test
    void shouldMapChurchToResponseWithSubChurches() {
        Church child = Church.builder()
                .id(2L)
                .name("Child Church")
                .build();

        Church church = Church.builder()
                .id(1L)
                .name("Main Church")
                .subChurches(List.of(child))
                .build();

        ChurchResponse response = ChurchMapper.toResponse(church);

        assertNotNull(response);
        assertEquals(1, response.getSubChurches().size());
        assertEquals("Child Church", response.getSubChurches().getFirst().getName());
    }
}
