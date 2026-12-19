package ledger;

import java.util.Arrays;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Audit ledger entry point.
 *
 * <p>Enables the 5-minute integrity schedule.</p>
 */
@SpringBootApplication
@EnableScheduling
public class AuditLedgerApplication {

  /** Property that turns one context start into a migration run. */
  public static final String MIGRATION_ONLY = "migration.only";

  public static void main(String[] args) {
    run(args);
  }

  /**
   * Runs the application and returns its context.
   *
   * <p>When {@code migration.only=true} is requested, the web server is
   * disabled before the context starts (so nothing binds a port) and the
   * context is closed right after startup. Liquibase has already applied the
   * changelog at that point, and the process exits 0 without serving
   * traffic. The normal runtime path leaves the context open.</p>
   *
   * @param args command-line arguments
   * @return the started context, already closed in migration-only mode
   */
  public static ConfigurableApplicationContext run(String[] args) {
    SpringApplication application = new SpringApplication(AuditLedgerApplication.class);
    if (migrationOnlyRequested(args)) {
      application.setWebApplicationType(WebApplicationType.NONE);
    }
    ConfigurableApplicationContext context = application.run(args);
    if (context.getEnvironment().getProperty(MIGRATION_ONLY, Boolean.class, false)) {
      context.close();
    }
    return context;
  }

  private static boolean migrationOnlyRequested(String[] args) {
    return Arrays.stream(args)
        .anyMatch(arg -> ("--" + MIGRATION_ONLY + "=true").equalsIgnoreCase(arg))
        || "true".equalsIgnoreCase(System.getenv("MIGRATION_ONLY"));
  }
}
