package com.mikkytrionze.churchmanagement.contract;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.deacon.api.DeaconController;
import com.mikkytrionze.churchmanagement.deacon.domain.service.DeaconService;
import com.mikkytrionze.churchmanagement.elder.api.ElderController;
import com.mikkytrionze.churchmanagement.elder.domain.service.ElderService;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.api.response.RoleHolderPage;
import com.mikkytrionze.churchmanagement.member.api.response.RoleHolderResponse;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.exception.SelfTargetNotAllowedException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T112 / T107 — HTTP contract for the deacon/elder management surfaces. The page envelope must
 * stay {@code {content, page}}, every holder row must carry {@code roleAuditProvenance},
 * prospective-search rows must not, and missing/out-of-scope ids must be indistinguishable.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"DEACONS:VIEW", "DEACONS:READ", "DEACONS:UPDATE", "ELDERS:VIEW", "ELDERS:READ"})
class DeaconElderScopingContractTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DeaconService deaconService;

    @MockitoBean
    private ElderService elderService;

    private static RoleHolderPage holderPage(String provenance) {
        MemberResponse row = MemberResponse.builder()
                .id(1L).userId(77L).firstName("Ada").lastName("Admin").build();
        return new RoleHolderPage(
                List.of(RoleHolderResponse.from(row, provenance)),
                PageRequest.of(0, 20), 1);
    }

    private static String normalize(String body) {
        return body.replaceAll("\"message\":\"[^\"]*\"", "\"message\":\"\"")
                .replaceAll("\"timestamp\":\"[^\"]*\"", "\"timestamp\":\"\"")
                .replaceAll("\"path\":\"[^\"]*\"", "\"path\":\"\"")
                .replaceAll("\"correlationId\":\"[^\"]*\"", "\"correlationId\":\"\"");
    }

    @Test
    void deaconListKeepsThePageEnvelopeAndCarriesProvenanceOnEveryHolderRow() throws Exception {
        when(deaconService.fetchDeacons(any(Pageable.class))).thenReturn(holderPage("VERIFIED"));

        mockMvc.perform(get("/api/v1/deacons"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].userId").value(77))
                .andExpect(jsonPath("$.content[0].roleAuditProvenance").value("VERIFIED"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void elderListKeepsThePageEnvelopeAndCarriesProvenanceOnEveryHolderRow() throws Exception {
        when(elderService.getElders(any(Pageable.class))).thenReturn(holderPage("UNVERIFIED"));

        mockMvc.perform(get("/api/v1/elders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].roleAuditProvenance").value("UNVERIFIED"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void prospectiveSearchStaysAMemberPageWithoutAProvenanceMarker() throws Exception {
        Page<MemberResponse> page = new PageImpl<>(List.of(
                MemberResponse.builder().id(2L).firstName("Bola").build()),
                PageRequest.of(0, 20), 1);
        when(deaconService.searchProspectiveDeacons(eq("bo"), any(Pageable.class))).thenReturn(page);
        when(elderService.searchEligibleMembersForElder(eq("bo"), any(Pageable.class))).thenReturn(page);

        mockMvc.perform(get("/api/v1/deacons/search").param("query", "bo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(2))
                .andExpect(jsonPath("$.content[0].roleAuditProvenance").doesNotExist())
                .andExpect(jsonPath("$.page.totalElements").value(1));
        mockMvc.perform(get("/api/v1/elders/search").param("query", "bo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].roleAuditProvenance").doesNotExist())
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void outOfScopeAndMissingDeaconDetailsReturnTheSame404Body() throws Exception {
        when(deaconService.getDeacon(404L)).thenThrow(new ResourceNotFoundException("Deacon", 404L));
        when(deaconService.getDeacon(999L)).thenThrow(new ResourceNotFoundException("Deacon", 999L));

        String outOfScope = mockMvc.perform(get("/api/v1/deacons/404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andReturn().getResponse().getContentAsString();
        String missing = mockMvc.perform(get("/api/v1/deacons/999"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(normalize(outOfScope)).isEqualTo(normalize(missing));
    }

    @Test
    void outOfScopeAndMissingElderDetailsReturnTheSame404Body() throws Exception {
        when(elderService.getElder(404L)).thenThrow(new ResourceNotFoundException("Elder not found!"));
        when(elderService.getElder(999L)).thenThrow(new ResourceNotFoundException("Elder not found!"));

        String outOfScope = mockMvc.perform(get("/api/v1/elders/404"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        String missing = mockMvc.perform(get("/api/v1/elders/999"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(normalize(outOfScope)).isEqualTo(normalize(missing));
    }

    @Test
    void aSelfTargetedDeaconUpdateIsForbiddenWithTheFixedCode() throws Exception {
        when(deaconService.updateDeacon(eq(1L), any(UpdateMemberRequest.class)))
                .thenThrow(new SelfTargetNotAllowedException("this operation"));

        mockMvc.perform(put("/api/v1/deacons/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"F","lastName":"L","gender":"MALE","churchId":1,
                                 "isBaptised":false,"tel":"08000000001"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_TARGET_FORBIDDEN"));
    }

    @Test
    void controllerAnnotationsKeepTheDocumentedPermissionKeys() throws Exception {
        assertPreAuthorize(DeaconController.class.getMethod("getDeacons", Pageable.class), "DEACONS", "VIEW");
        assertPreAuthorize(DeaconController.class.getMethod("getDeacon", Long.class), "DEACONS", "READ");
        assertPreAuthorize(DeaconController.class.getMethod("updateDeacon", Long.class, UpdateMemberRequest.class), "DEACONS", "UPDATE");
        assertPreAuthorize(DeaconController.class.getMethod("search", String.class, Pageable.class), "DEACONS", "VIEW");
        assertPreAuthorize(ElderController.class.getMethod("elders", Pageable.class), "ELDERS", "VIEW");
        assertPreAuthorize(ElderController.class.getMethod("elder", Long.class), "ELDERS", "READ");
        assertPreAuthorize(ElderController.class.getMethod("search", String.class, Pageable.class), "ELDERS", "VIEW");
    }

    private static void assertPreAuthorize(java.lang.reflect.Method method, String resource, String action)
            throws Exception {
        PreAuthorize annotation = method.getAnnotation(PreAuthorize.class);
        org.assertj.core.api.Assertions.assertThat(annotation)
                .as("%s must be protected", method.getName()).isNotNull();
        org.assertj.core.api.Assertions.assertThat(annotation.value())
                .contains("'" + resource + "'", "'" + action + "'");
    }


    @Test
    void deaconAndElderDetailKeepTheUnchangedManagementSchema() throws Exception {
        MemberResponse detail = MemberResponse.builder()
                .id(1L).userId(77L).isAdmin(true).firstName("Ada").lastName("Admin").build();
        when(deaconService.getDeacon(1L)).thenReturn(detail);
        when(elderService.getElder(1L)).thenReturn(detail);

        mockMvc.perform(get("/api/v1/deacons/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(77))
                .andExpect(jsonPath("$.admin").value(true))
                .andExpect(jsonPath("$.roleAuditProvenance").doesNotExist());
        mockMvc.perform(get("/api/v1/elders/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(77))
                .andExpect(jsonPath("$.admin").value(true))
                .andExpect(jsonPath("$.roleAuditProvenance").doesNotExist());
    }
}
