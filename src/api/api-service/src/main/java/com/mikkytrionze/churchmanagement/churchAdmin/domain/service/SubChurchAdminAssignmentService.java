package com.mikkytrionze.churchmanagement.churchAdmin.domain.service;

import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.churchAdmin.api.response.SubChurchAdminAssignmentResponse;

import java.util.List;

public interface SubChurchAdminAssignmentService {
    List<SubChurchAdminAssignmentResponse> list(Long churchId);
    SubChurchAdminAssignmentResponse assign(Long churchId, SubChurchAdminAssignmentRequest request);
    SubChurchAdminAssignmentResponse change(Long churchId, Long assignmentId, SubChurchAdminAssignmentRequest request);
    void remove(Long churchId, Long assignmentId);
}
