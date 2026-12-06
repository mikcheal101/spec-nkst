package com.mikkytrionze.churchmanagement.dashboard.domain.provider;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Typed binding for optional dashboard contribution/project providers. */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "dashboard.providers")
public class DashboardProviderProperties {

    private Provider contributions = new Provider();
    private Provider projects = new Provider();

    public Provider provider(String name) {
        return "contributions".equalsIgnoreCase(name) ? contributions : projects;
    }

    @Getter
    @Setter
    public static class Provider {
        private boolean enabled = false;
        private String url = "";
        /** Live value resolves from {@code dashboard.providers.*.timeout-ms}; this is the documented fallback. */
        private int timeoutMs = 250;
    }
}
