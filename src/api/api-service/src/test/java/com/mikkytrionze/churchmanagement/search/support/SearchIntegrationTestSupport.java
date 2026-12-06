package com.mikkytrionze.churchmanagement.search.support;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Assumptions;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * T007 - shared Testcontainers support for search integration tests.
 *
 * <p>Starts one MySQL 8 container and one Elasticsearch 9 container per test JVM, registers the
 * dynamic datasource/search properties, and exposes index cleanup helpers. When Docker is not
 * available the calling test is aborted with an explicit message rather than skipped silently, so
 * a local environment gap is visible in the build output.</p>
 */
public final class SearchIntegrationTestSupport {

    private static final String MYSQL_IMAGE = "mysql:8.0";
    private static final String ELASTICSEARCH_IMAGE = "docker.elastic.co/elasticsearch/elasticsearch:9.2.8";
    private static final boolean DOCKER_AVAILABLE = DockerClientFactory.instance().isDockerAvailable();

    private static MySQLContainer<?> mysql;
    private static GenericContainer<?> elasticsearch;

    private SearchIntegrationTestSupport() {
    }

    /** Abort the current test with a clear message when Docker is not reachable. */
    public static void assumeDockerAvailable() {
        Assumptions.assumeTrue(
                DOCKER_AVAILABLE,
                "Docker is unavailable; start Docker Desktop/Colima to run the search integration tests "
                        + "(MySQL 8 and Elasticsearch 9 Testcontainers).");
    }

    public static synchronized MySQLContainer<?> mysql() {
        assumeDockerAvailable();
        if (mysql == null || !mysql.isRunning()) {
            // Assign only after a successful start: the previous version stored the
            // reference first, so a failed start left a non-running container in the
            // field and every later caller failed with the misleading
            // "Mapped port can only be obtained after the container is started"
            // instead of the real start failure.
            MySQLContainer<?> started = new MySQLContainer<>(DockerImageName.parse(MYSQL_IMAGE))
                    .withDatabaseName("church_search_test")
                    .withUsername("search")
                    .withPassword("search");
            started.start();
            mysql = started;
        }
        return mysql;
    }

    public static synchronized GenericContainer<?> elasticsearch() {
        assumeDockerAvailable();
        if (elasticsearch == null || !elasticsearch.isRunning()) {
            GenericContainer<?> started = new GenericContainer<>(DockerImageName.parse(ELASTICSEARCH_IMAGE))
                    .withEnv("discovery.type", "single-node")
                    .withEnv("xpack.security.enabled", "false")
                    .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m")
                    .withExposedPorts(9200)
                    .waitingFor(Wait.forHttp("/_cluster/health")
                            .forPort(9200)
                            // Five minutes: a Testcontainer Elasticsearch that shares the
                            // host with four browser suites can need more than the previous
                            // three-minute budget before /_cluster/health answers.
                            .withStartupTimeout(Duration.ofMinutes(5)));
            started.start();
            elasticsearch = started;
        }
        return elasticsearch;
    }

    public static String elasticsearchUrl() {
        GenericContainer<?> container = elasticsearch();
        return "http://" + container.getHost() + ":" + container.getMappedPort(9200);
    }

    /** Register the container-backed datasource and search properties on a Spring test context. */
    public static void registerProperties(DynamicPropertyRegistry registry) {
        MySQLContainer<?> database = mysql();
        registry.add("spring.datasource.url", database::getJdbcUrl);
        registry.add("spring.datasource.username", database::getUsername);
        registry.add("spring.datasource.password", database::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.MySQLDialect");
        registry.add("search.elasticsearch.url", SearchIntegrationTestSupport::elasticsearchUrl);
        // The production defaults (1s connect / 2s socket) are tuned for a warm,
        // dedicated cluster. A Testcontainer Elasticsearch on a developer host that is
        // also running four browser suites can take longer than 2s to answer a PUT
        // _create, which surfaced as SocketTimeoutException inside
        // SearchReindexService.createIndex (see corrections entry 39). These are
        // integration tests of behaviour, not of client timeout tuning, so widen the
        // transport timeouts here only; the shipped defaults are unchanged.
        registry.add("search.elasticsearch.connect-timeout-ms", () -> 10_000);
        registry.add("search.elasticsearch.socket-timeout-ms", () -> 30_000);
        registry.add("search.elasticsearch.refresh-wait-timeout-ms", () -> 10_000);
    }

    /** Delete both physical search indices for the given prefix, tolerating an absent index. */
    public static void resetSearchIndices(String prefix) {
        assumeDockerAvailable();
        deleteIndices(prefix + "-churches-v1", prefix + "-members-v1");
    }

    public static void deleteIndices(String... indices) {
        assumeDockerAvailable();
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        for (String index : indices) {
            HttpRequest request = HttpRequest.newBuilder(URI.create(elasticsearchUrl() + "/" + index))
                    .timeout(Duration.ofSeconds(10))
                    .DELETE()
                    .build();
            try {
                HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
                int status = response.statusCode();
                if (status != 200 && status != 404) {
                    throw new IllegalStateException("Failed to delete index " + index + ": HTTP " + status);
                }
            } catch (IOException exception) {
                throw new IllegalStateException("Failed to delete index " + index, exception);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while deleting index " + index, exception);
            }
        }
    }
}
