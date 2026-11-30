package com.mikkytrionze.churchmanagement.church.application.mapper;

import com.mikkytrionze.churchmanagement.church.application.dto.ChurchDTO;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.pastor.application.dto.PastorDTO;
import com.mikkytrionze.churchmanagement.pastor.application.mapper.PastorMapper;
import com.mikkytrionze.churchmanagement.pastor.domain.model.Pastor;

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

    public static Church toEntity(ChurchDTO churchDTO) {
        if (Objects.isNull(churchDTO)) {
            return null;
        }

        Church parentCHurch = ChurchMapper.toEntity(churchDTO.getParentChurch());

        List<Pastor> pastors = churchDTO.getPastors() == null ? List.of() : churchDTO.getPastors().stream()
                .map(PastorMapper::toEntity)
                .toList();

        List<Church> subChurches = churchDTO.getSubChurches() == null ? List.of() : churchDTO.getSubChurches().stream()
                .map(ChurchMapper::toEntity)
                .toList();

        return Church.builder()
                .parentChurch(parentCHurch)
                .name(churchDTO.getName())
                .address(churchDTO.getAddress())
                .telNumber(churchDTO.getTelNumber())
                .emailAddress(churchDTO.getEmailAddress())
                .pastors(pastors)
                .subChurches(subChurches)
                .build();
    }
}
