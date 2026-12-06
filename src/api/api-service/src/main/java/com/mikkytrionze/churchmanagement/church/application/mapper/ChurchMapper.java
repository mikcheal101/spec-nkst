package com.mikkytrionze.churchmanagement.church.application.mapper;

import com.mikkytrionze.churchmanagement.church.application.dto.ChurchDTO;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.pastor.application.dto.PastorDTO;
import com.mikkytrionze.churchmanagement.pastor.application.mapper.PastorMapper;

import java.util.List;
import java.util.Objects;

public class ChurchMapper {

    public static ChurchDTO toDTO(Church church, boolean fetchChildren) {
        if (Objects.isNull(church)) {
            return null;
        }

        ChurchDTO parentChurch = ChurchMapper.toDTO(church.getParentChurch(), false);

        List<ChurchDTO> subChurches = fetchChildren && church.getSubChurches() != null ? church.getSubChurches().stream()
                .map(subChurch -> ChurchMapper.toDTO(subChurch, true))
                .toList() : List.of();

        List<PastorDTO> pastors = fetchChildren && church.getPastors() != null ? church.getPastors().stream()
                .map(PastorMapper::toDTO)
                .toList() : List.of();

        return ChurchDTO.builder()
                .id(church.getId())
                .name(church.getName())
                .address(church.getAddress())
                .telNumber(church.getTelNumber())
                .emailAddress(church.getEmailAddress())
                .status(church.getStatus())
                .churchType(church.getChurchType())
                .parentChurch(parentChurch)
                .pastors(pastors)
                .subChurches(subChurches)
                .build();
    }

    public static ChurchResponse toResponse(Church church) {
        if (Objects.isNull(church)) {
            return null;
        }

        ChurchDTO parentChurch = ChurchMapper.toDTO(church.getParentChurch(), false);

        List<PastorDTO> pastors = church.getPastors() == null ? List.of() : church.getPastors().stream()
                .map(PastorMapper::toDTO)
                .toList();

        List<ChurchDTO> subChurches = church.getSubChurches() == null ? List.of() : church.getSubChurches().stream()
                .map(subChurch -> ChurchMapper.toDTO(subChurch, true))
                .toList();

        return ChurchResponse.builder()
                .id(church.getId())
                .name(church.getName())
                .address(church.getAddress())
                .telNumber(church.getTelNumber())
                .emailAddress(church.getEmailAddress())
                .status(church.getStatus())
                .churchType(church.getChurchType())
                .parentChurch(parentChurch)
                .subChurches(subChurches)
                .pastors(pastors)
                .build();
    }
}
