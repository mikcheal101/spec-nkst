package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.api.request.CommunicantApprovalRequest;
import com.mikkytrionze.churchmanagement.member.api.request.TierControlRequest;
import com.mikkytrionze.churchmanagement.member.api.request.TierDowngradeRequest;
import com.mikkytrionze.churchmanagement.member.api.request.TierTransitionRequest;
import com.mikkytrionze.churchmanagement.member.api.request.TierUpgradeRequest;
import com.mikkytrionze.churchmanagement.member.api.response.CommunicantSubmissionResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MeTierResponse;
import com.mikkytrionze.churchmanagement.member.api.response.TierTransitionResponse;
import com.mikkytrionze.churchmanagement.member.application.service.MemberTierApprovalService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberTierTransitionService;
import com.mikkytrionze.churchmanagement.member.domain.enums.TierOperation;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * Branch coverage for {@link MemberTierController}: every tier edge delegates
 * to the owning service and the success envelope carries the correlation id.
 */
@ExtendWith(MockitoExtension.class)
class MemberTierControllerBranchTest {

    @Mock private MemberTierTransitionService transitionService;
    @Mock private MemberTierApprovalService approvalService;

    private MemberTierController controller() {
        return new MemberTierController(transitionService, approvalService);
    }

    private TierTransitionResponse canned() {
        return TierTransitionResponse.builder().memberId("5").churchId("7")
                .beforeTier("GUEST").afterTier("STANDARD_MEMBER").version(1L)
                .correlationId("corr-1").build();
    }

    @Test
    void transitionDelegatesAndEchoesCorrelation() {
        TierTransitionRequest request = TierTransitionRequest.builder().targetMemberId(5L).churchId(7L)
                .operation(TierOperation.UPGRADE_TO_STANDARD).expectedVersion(0L).build();
        TierTransitionResponse expected = canned();
        when(transitionService.transition(request)).thenReturn(expected);

        var response = controller().transition(request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(expected);
        assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isEqualTo("corr-1");
    }

    @Test
    void callerTierDelegates() {
        MeTierResponse expected = MeTierResponse.builder().memberId(5L).tier("GUEST").build();
        when(transitionService.currentCallerTier()).thenReturn(expected);

        var response = controller().myTier();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(expected);
    }

    @Test
    void upgradeDelegates() {
        TierTransitionResponse expected = canned();
        when(transitionService.upgradeToStandard(5L, null, 0L, null)).thenReturn(expected);
        TierUpgradeRequest request = TierUpgradeRequest.builder().expectedVersion(0L).build();

        assertThat(controller().upgrade(5L, request).getBody()).isSameAs(expected);
    }

    @Test
    void approvalDelegates() {
        TierTransitionResponse expected = canned();
        when(approvalService.approveToVerified(5L, null, 0L)).thenReturn(expected);
        CommunicantApprovalRequest request = CommunicantApprovalRequest.builder()
                .expectedVersion(0L).build();

        assertThat(controller().approve(5L, request).getBody()).isSameAs(expected);
    }

    @Test
    void downgradeDelegates() {
        TierTransitionResponse expected = canned();
        when(transitionService.downgrade(5L, null, 0L, "GUEST", "cause")).thenReturn(expected);
        TierDowngradeRequest request = TierDowngradeRequest.builder()
                .expectedVersion(0L).targetTier("GUEST").reason("cause").build();

        assertThat(controller().downgrade(5L, request).getBody()).isSameAs(expected);
    }

    @Test
    void suspendDelegates() {
        TierTransitionResponse expected = canned();
        when(transitionService.suspend(5L, null, 0L, "cause")).thenReturn(expected);
        TierControlRequest request = TierControlRequest.builder()
                .expectedVersion(0L).reason("cause").build();

        assertThat(controller().suspend(5L, request).getBody()).isSameAs(expected);
    }

    @Test
    void revokeDelegates() {
        TierTransitionResponse expected = canned();
        when(transitionService.revoke(5L, null, 0L, "cause")).thenReturn(expected);
        TierControlRequest request = TierControlRequest.builder()
                .expectedVersion(0L).reason("cause").build();

        assertThat(controller().revoke(5L, request).getBody()).isSameAs(expected);
    }

    @Test
    void reinstateDelegates() {
        TierTransitionResponse expected = canned();
        when(transitionService.reinstate(5L, null, 0L)).thenReturn(expected);
        TierControlRequest request = TierControlRequest.builder().expectedVersion(0L).build();

        assertThat(controller().reinstate(5L, request).getBody()).isSameAs(expected);
    }

    @Test
    void reInviteDelegates() {
        TierTransitionResponse expected = canned();
        when(transitionService.reInvite(5L, null, 0L)).thenReturn(expected);
        TierControlRequest request = TierControlRequest.builder().expectedVersion(0L).build();

        assertThat(controller().reInvite(5L, request).getBody()).isSameAs(expected);
    }

    @Test
    void serviceDenialPropagates() {
        TierTransitionRequest request = TierTransitionRequest.builder().targetMemberId(5L).churchId(7L)
                .operation(TierOperation.REVOKE).expectedVersion(0L).reason("x").build();
        when(transitionService.transition(request)).thenThrow(new TierDenialProblem());

        assertThatThrownBy(() -> controller().transition(request))
                .isInstanceOf(TierDenialProblem.class);
    }

    private CommunicantSubmissionResponse submission(String status) {
        return CommunicantSubmissionResponse.builder().memberId("5").churchId("7")
                .submissionStatus(status).version(1L).correlationId("corr-s").build();
    }

    @Test
    void submissionWithCompleteEvidenceMapsTo200() {
        CommunicantSubmissionResponse expected = submission("SUBMITTED");
        when(approvalService.submitCommunicant(7L)).thenReturn(expected);

        var response = controller().submitCommunicant(Map.of("churchId", 7L));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(expected);
        assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isEqualTo("corr-s");
    }

    @Test
    void submissionWithIncompleteEvidenceMapsTo422() {
        CommunicantSubmissionResponse expected = submission("EVIDENCE_INCOMPLETE");
        when(approvalService.submitCommunicant(null)).thenReturn(expected);

        var response = controller().submitCommunicant(null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).isSameAs(expected);
        assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isEqualTo("corr-s");
    }

    @Test
    void submissionBindsStringChurchIdAndIgnoresExtraFields() {
        CommunicantSubmissionResponse expected = submission("SUBMITTED");
        when(approvalService.submitCommunicant(7L)).thenReturn(expected);

        var response = controller().submitCommunicant(
                Map.of("churchId", "7", "expectedVersion", 0L, "approved", true));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(expected);
    }

    @Test
    void submissionWithMalformedChurchIdFallsBackToMemberChurch() {
        CommunicantSubmissionResponse expected = submission("EVIDENCE_INCOMPLETE");
        when(approvalService.submitCommunicant(null)).thenReturn(expected);

        var response = controller().submitCommunicant(Map.of("churchId", "not-a-church"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).isSameAs(expected);
    }
}
