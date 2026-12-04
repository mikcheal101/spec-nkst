package com.mikkytrionze.churchmanagement.member.application.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.api.response.MemberDirectoryResponse;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class MemberDirectoryMapperTest {

    @Test
    void mapsOnlyTheAllowListedFieldsAndAlwaysMarksReadOnly() {
        Church church = Church.builder().id(3L).name("A1").address("1 Main").parentChurch(
                Church.builder().id(1L).name("A").build()).build();
        Member member = Member.builder()
                .id(9L).userId(77L).firstName("Ada").middleName("M").lastName("Obi")
                .gender(Gender.FEMALE).address("1 Main").tel("080").emailAddress("ada@example.test")
                .isBaptised(true).isAdmin(true).church(church)
                .baptismRecord(BaptismRecord.builder().id(5L).serialNumber(1).build())
                .build();

        MemberDirectoryResponse response = MemberDirectoryMapper.toResponse(member);

        assertThat(response.isReadOnly()).isTrue();
        assertThat(response.getChurch().getId()).isEqualTo(3L);
        assertThat(response.getChurch().getName()).isEqualTo("A1");
        assertThat(response.getChurch().getAddress()).isEqualTo("1 Main");

        Set<String> fields = Arrays.stream(MemberDirectoryResponse.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet());
        assertThat(fields).containsExactlyInAnyOrder(
                "id", "firstName", "middleName", "lastName", "gender", "address", "tel",
                "emailAddress", "church", "readOnly");
        assertThat(fields).doesNotContain("userId", "admin", "userType", "baptised",
                "baptismRecord", "roles", "permissions", "credential", "accountStatus");

        Set<String> churchFields = Arrays.stream(
                        com.mikkytrionze.churchmanagement.member.api.response.DirectoryChurch.class
                                .getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet());
        assertThat(churchFields).containsExactlyInAnyOrder("id", "name", "address");
    }


    @Test
    void nullMemberMapsToNull() {
        assertThat(MemberDirectoryMapper.toResponse(null)).isNull();
    }

    @Test
    void nullGenderAndChurchMapToNullWithoutInventingValues() {
        Member member = Member.builder().id(10L).firstName("Bola").lastName("Member").gender(null).build();

        MemberDirectoryResponse response = MemberDirectoryMapper.toResponse(member);

        assertThat(response.getId()).isEqualTo(10L);
        assertThat(response.getGender()).isNull();
        assertThat(response.getChurch()).isNull();
        assertThat(response.isReadOnly()).isTrue();
    }
}
