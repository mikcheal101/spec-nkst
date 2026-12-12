package contrib.config;

import java.util.TimeZone;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shared Jackson wiring for the contributions service.
 */
@Configuration
public class JacksonConfig {

  private static final String UTC_ZONE_ID = "UTC";

  /**
   * Provides the shared object mapper used for audit payloads.
   *
   * @return configured mapper with UTC instants and tolerant reads
   */
  @Bean
  public ObjectMapper objectMapper() {
    return JsonMapper.builder()
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
        .configure(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS, false)
        .defaultTimeZone(TimeZone.getTimeZone(UTC_ZONE_ID))
        .build();
  }
}
