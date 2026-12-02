package com.mikkytrionze.churchmanagement.search.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.search.api.request.SearchReindexRequest;
import com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService;
import com.mikkytrionze.churchmanagement.search.application.service.SearchReindexService;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** T067 - super-admin reindex command handling. */
@ExtendWith(MockitoExtension.class)
class AdminSearchReindexControllerTest {

    @Mock private SearchReindexService reindexService;
    @Mock private SearchOutboxService outboxService;

    @InjectMocks private AdminSearchReindexController controller;

    private com.mikkytrionze.churchmanagement.search.api.response.SearchReindexResponse response(
            List<String> types, boolean dryRun) {
        Instant now = Instant.now();
        return new com.mikkytrionze.churchmanagement.search.api.response.SearchReindexResponse(
                true, types, dryRun, now, now, java.util.Map.of());
    }

    @Test
    void nullRequestRebuildsAllTypesWithoutDryRun() {
        when(reindexService.reindex(isNull(), eq(false))).thenReturn(response(List.of("CHURCH", "MEMBER"), false));

        var result = controller.reindex(null);

        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getBody()).isNotNull();
        assertThat(result.getBody().types()).containsExactly("CHURCH", "MEMBER");
        assertThat(result.getBody().dryRun()).isFalse();
    }

    @Test
    void requestParsesTypesAndDryRun() {
        when(reindexService.reindex(eq(List.of(SearchEntityType.CHURCH)), eq(true)))
                .thenReturn(response(List.of("CHURCH"), true));

        var result = controller.reindex(new SearchReindexRequest(List.of("church"), true));

        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getBody()).isNotNull();
        assertThat(result.getBody().dryRun()).isTrue();
    }

    @Test
    void emptyTypesMeansAllTypes() {
        when(reindexService.reindex(isNull(), eq(false))).thenReturn(response(List.of("CHURCH"), false));

        controller.reindex(new SearchReindexRequest(List.of(), null));

        verify(reindexService).reindex(isNull(), eq(false));
    }

    @Test
    void nullTypesWithDryRunStillRebuildsAllTypes() {
        when(reindexService.reindex(isNull(), eq(true))).thenReturn(response(List.of("CHURCH"), true));

        controller.reindex(new SearchReindexRequest(null, true));

        verify(reindexService).reindex(isNull(), eq(true));
    }

    @Test
    void unknownTypeIsRejected() {
        assertThatThrownBy(() -> controller.reindex(new SearchReindexRequest(List.of("ANNOUNCEMENT"), false)))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.INVALID_RESULT_TYPE);
    }

    @Test
    void requeueFailedOutboxRowsReturnsTheAffectedCount() {
        when(outboxService.requeueFailed()).thenReturn(4);

        var result = controller.requeueFailedOutboxRows();

        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getBody()).containsEntry("requeued", 4);
    }

    @Test
    void runningReindexIsRejectedWithConflictSemantics() {
        when(reindexService.isRunning()).thenReturn(true);

        assertThatThrownBy(() -> controller.reindex(null))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.REINDEX_IN_PROGRESS);
        verify(reindexService, org.mockito.Mockito.never()).reindex(any(), org.mockito.ArgumentMatchers.anyBoolean());
    }
}
