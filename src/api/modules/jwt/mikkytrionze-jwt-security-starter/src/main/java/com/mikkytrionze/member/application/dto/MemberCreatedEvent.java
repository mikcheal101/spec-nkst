package com.mikkytrionze.member.application.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class MemberCreatedEvent {
    private Long memberId;
    private String username;
    private String password;
    private List<String> roles;
}
