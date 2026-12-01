package com.mikkytrionze.churchmanagement.search.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * T097 - automated logging audit. Entity ids/type names are useful operational context, but raw
 * query text (possible PII), bearer tokens, and Elasticsearch credentials must never be logged.
 */
class LoggingSafetyTest {

    private static final List<String> FORBIDDEN_FRAGMENTS = List.of(
            "normalizedquery", "originalquery", "trimmedquery", "getquery()",
            "authorization", "bearertoken", "password", "credential", "api_key", "apikey");

    @Test
    void searchAndDashboardLogsNeverIncludeQueryTextTokensOrCredentials() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path source : sources("search", "dashboard")) {
            List<String> lines = Files.readAllLines(source);
            for (int index = 0; index < lines.size(); index++) {
                String line = lines.get(index);
                if (!isLogStatement(line)) {
                    continue;
                }
                String lower = line.toLowerCase(Locale.ROOT);
                for (String fragment : FORBIDDEN_FRAGMENTS) {
                    if (lower.contains(fragment)) {
                        violations.add(source.getFileName() + ":" + (index + 1) + " logs '" + fragment + "'");
                    }
                }
            }
        }
        assertThat(violations).as("log statements must not contain query text, tokens, or credentials").isEmpty();
    }

    @Test
    void outboxAndSearchLogsIncludeEntityIdentifiersInsteadOfQueryText() throws IOException {
        String outboxService = read("search/application/service/SearchOutboxService.java");
        assertThat(outboxService).contains("log.debug(").contains("type").contains("id");

        String dispatcher = read("search/application/service/SearchOutboxDispatcher.java");
        assertThat(dispatcher).contains("row.getId()").contains("log.warn(").contains("log.error(");

        String initializer = read("search/infrastructure/elasticsearch/SearchIndexInitializer.java");
        assertThat(initializer).contains("log.info(").contains("index");
    }

    private boolean isLogStatement(String line) {
        String trimmed = line.trim();
        return trimmed.startsWith("log.") || trimmed.contains(" log.") || trimmed.startsWith("logger.");
    }

    private String read(String relative) throws IOException {
        Path file = moduleRoot().resolve("src/main/java/com/mikkytrionze/churchmanagement").resolve(relative);
        return Files.readString(file);
    }

    private List<Path> sources(String... packages) throws IOException {
        List<Path> files = new ArrayList<>();
        for (String packageName : packages) {
            Path root = moduleRoot().resolve("src/main/java/com/mikkytrionze/churchmanagement").resolve(packageName);
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter(path -> path.toString().endsWith(".java")).forEach(files::add);
            }
        }
        return files;
    }

    private Path moduleRoot() {
        Path current = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve("src/main/java/com/mikkytrionze/churchmanagement");
            if (Files.isDirectory(candidate)) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate the api-service module from " + System.getProperty("user.dir"));
    }
}
