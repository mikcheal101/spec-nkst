package contrib.domain;

// How one payment intent reaches the gateway. Checkout starts a hosted
// payment; a dedicated virtual account waits for a bank transfer.
public enum ContributionChannel {
  PAYSTACK_CHECKOUT,
  DEDICATED_VIRTUAL_ACCOUNT
}
