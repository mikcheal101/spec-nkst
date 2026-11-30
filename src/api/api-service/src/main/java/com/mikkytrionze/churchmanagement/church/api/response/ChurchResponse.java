package com.mikkytrionze.churchmanagement.church.api.response;

import com.mikkytrionze.churchmanagement.church.application.dto.ChurchDTO;
import com.mikkytrionze.churchmanagement.pastor.application.dto.PastorDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class ChurchResponse {
    private Long id;
    private String name;
    private String address;
    private String telNumber;
    private String emailAddress;
    private String status;
    private String churchType;
    private ChurchDTO parentChurch;
    private List<PastorDTO> pastors;
    private List<ChurchDTO> subChurches;
}
