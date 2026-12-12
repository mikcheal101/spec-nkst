package contrib;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Contributions entry point.
 *
 * <p>Enables the 5-minute integrity schedule.</p>
 */
@SpringBootApplication
@EnableScheduling
public class ContributionsApplication {

  public static void main(String[] args) {
    SpringApplication.run(ContributionsApplication.class, args);
  }
}
