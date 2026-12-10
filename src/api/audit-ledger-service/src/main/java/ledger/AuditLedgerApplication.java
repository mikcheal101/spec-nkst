package ledger;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Audit ledger entry point.
 *
 * <p>Enables the 5-minute integrity schedule.</p>
 */
@SpringBootApplication
@EnableScheduling
public class AuditLedgerApplication {

  public static void main(String[] args) {
    SpringApplication.run(AuditLedgerApplication.class, args);
  }
}
