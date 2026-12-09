package com.mikkytrionze.announcement.application.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.proto.church.ChurchServiceGrpc;
import com.mikkytrionze.proto.church.GetChurchRequest;
import com.mikkytrionze.proto.church.GetChurchResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Verifies the token is forwarded to the Church gRPC service and the response
 * is returned to the caller.
 */
@ExtendWith(MockitoExtension.class)
class ChurchGrpcClientImplTest {

    @Mock private ChurchServiceGrpc.ChurchServiceBlockingStub stub;

    @Test
    void forwardsTokenAndReturnsResponse() {
        GetChurchResponse expected = GetChurchResponse.getDefaultInstance();
        when(stub.getChurchByToken(any(GetChurchRequest.class))).thenReturn(expected);
        ChurchGrpcClientImpl client = new ChurchGrpcClientImpl(stub);

        GetChurchResponse actual = client.getChurchByToken("token-1");

        assertThat(actual).isSameAs(expected);
        verify(stub).getChurchByToken(any(GetChurchRequest.class));
    }
}
