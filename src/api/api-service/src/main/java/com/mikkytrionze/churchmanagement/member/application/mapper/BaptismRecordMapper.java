package com.mikkytrionze.churchmanagement.member.application.mapper;

import com.mikkytrionze.churchmanagement.member.application.dto.BaptismRecordDTO;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;

import java.util.Objects;

public class BaptismRecordMapper {
    public static BaptismRecordDTO toDTO(BaptismRecord baptismRecord) {
        if (Objects.isNull(baptismRecord)) {
            return null;
        }

        return BaptismRecordDTO.builder()
                .id(baptismRecord.getId())
                .dateOfBaptism(baptismRecord.getDateOfBaptism())
                .baptizedBy(baptismRecord.getBaptizedBy())
                .bibleVerse(baptismRecord.getBibleVerse())
                .remark(baptismRecord.getRemark())
                .imageUri(baptismRecord.getImageUri())
                .serialNumber(baptismRecord.getSerialNumber())
                .worshipCenter(baptismRecord.getWorshipCenter())
                .build();
    }
}
