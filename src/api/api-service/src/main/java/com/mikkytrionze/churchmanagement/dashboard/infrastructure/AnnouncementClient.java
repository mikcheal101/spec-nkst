package com.mikkytrionze.churchmanagement.dashboard.infrastructure;

import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailability;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterUnavailableReason;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** T085 - bounded call to the announcement service count endpoint. */
@Component
public class AnnouncementClient {

    private final String baseUrl;
    private final RestClient restClient;

    public AnnouncementClient(
            @Value("${announcement.service.url:http://localhost:83}") String baseUrl,
            @Value("${announcement.service.timeout-ms:750}") int timeoutMs) {
        this.baseUrl = baseUrl;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    public CounterAvailability count() {
        if (baseUrl == null || baseUrl.isBlank()) {
            return CounterAvailability.unavailable(CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
        }
        try {
            return fetchCount();
        } catch (HttpClientErrorException exception) {
            return clientError(exception);
        } catch (ResourceAccessException exception) {
            return CounterAvailability.unavailable(CounterUnavailableReason.PROVIDER_TIMEOUT);
        } catch (RuntimeException exception) {
            return CounterAvailability.error(CounterUnavailableReason.PROVIDER_ERROR);
        }
    }

    private CounterAvailability fetchCount() {
        RestClient.RequestHeadersSpec<?> request = restClient.get().uri("/api/v1/announcements/count");
        String token = bearerToken();
        if (token != null) {
            request = request.header("Authorization", token);
        }
        Map<?, ?> body = request.retrieve().body(Map.class);
        Object count = body == null ? null : body.get("count");
        if (!(count instanceof Number number)) {
            return CounterAvailability.error(CounterUnavailableReason.PROVIDER_ERROR);
        }
        return CounterAvailability.available(number.longValue());
    }

    private static CounterAvailability clientError(HttpClientErrorException exception) {
        int status = exception.getStatusCode().value();
        if (status == 401 || status == 403) {
            return CounterAvailability.unavailable(CounterUnavailableReason.FORBIDDEN);
        }
        return CounterAvailability.error(CounterUnavailableReason.PROVIDER_ERROR);
    }

    private String bearerToken() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            String header = attributes.getRequest().getHeader("Authorization");
            if (header != null && !header.isBlank()) {
                return header;
            }
        }
        return null;
    }
}
