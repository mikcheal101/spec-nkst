package contrib.config;

/**
 * Coded 409: a stored intent's virtual account is gone and cannot be re-issued.
 *
 * <p>A replay never re-applies the new-submission currency policy. When the
 * issuance record was lost (restart, scale-out) and the current rail cannot
 * carry the stored currency, the intent stays intact and the caller gets this
 * precise conflict instead of a misleading currency rejection.
 */
public class VirtualAccountUnavailableException extends RuntimeException {

  public VirtualAccountUnavailableException() {
    super("virtual account unavailable");
  }
}
