package com.mikkytrionze.churchmanagement.member.application.mapper;

import com.mikkytrionze.churchmanagement.member.api.response.DirectoryChurch;
import com.mikkytrionze.churchmanagement.member.api.response.MemberDirectoryResponse;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;

/**
 * Maps a member aggregate to the allow-listed read-only directory projection. Reuses no
 * management/selector DTO so a future management field cannot leak into the projection by
 * accident.
 */
public final class MemberDirectoryMapper {

    private MemberDirectoryMapper() {
    }

    public static MemberDirectoryResponse toResponse(Member member) {
        if (member == null) {
            return null;
        }
        return MemberDirectoryResponse.builder()
                .id(member.getId())
                .firstName(member.getFirstName())
                .middleName(member.getMiddleName())
                .lastName(member.getLastName())
                .gender(member.getGender() == null ? null : member.getGender().name())
                .address(member.getAddress())
                .tel(member.getTel())
                .emailAddress(member.getEmailAddress())
                .church(toDirectoryChurch(member))
                .readOnly(true)
                .build();
    }

    private static DirectoryChurch toDirectoryChurch(Member member) {
        if (member.getChurch() == null) {
            return null;
        }
        return DirectoryChurch.builder()
                .id(member.getChurch().getId())
                .name(member.getChurch().getName())
                .address(member.getChurch().getAddress())
                .build();
    }
}
