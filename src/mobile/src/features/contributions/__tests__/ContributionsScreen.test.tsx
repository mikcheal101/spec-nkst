/**
 * T068 ContributionsScreen composition: Guest and ineligible hiding, the
 * member-visible tab, category load and retry, checkout submit, and the
 * dedicated-account path.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import type { TierPrincipal } from '../../../security/tierGuard';
import type { ContributionTransport } from '../api/contributionsApi';
import { ContributionsScreen } from '../ContributionsScreen';

const CATEGORIES = '/api/v1/contributions/categories';
const BANK = '/api/v1/contributions/bank-transfer/initiate';

const MEMBER: TierPrincipal = { tier: 'STANDARD_MEMBER', churchId: 'church-a' };
const COMMUNICANT: TierPrincipal = { tier: 'VERIFIED_COMMUNICANT', churchId: 'church-a' };

const CATEGORY_ROWS = [{ id: 7, name: 'Tithe', type: 'TITHE', active: true }];

function contributionBody(channel = 'PAYSTACK_CHECKOUT'): Record<string, unknown> {
  return {
    id: 42,
    categoryId: 7,
    amountMinor: 1250,
    currency: 'NGN',
    status: 'PENDING',
    channel,
    createdAt: '2026-01-01T00:00:00Z',
  };
}

const ACCOUNT = { bankName: 'Bank', accountNumber: '0123456789', accountName: 'NKST' };
const HISTORY_PAGE = { items: [], page: 0, size: 20, totalItems: 0, totals: {} };

interface Handlers {
  readonly categories?: unknown | (() => Promise<unknown>);
  readonly post?: unknown;
  readonly transfer?: unknown;
}

function resolveHandler(value: unknown, fallback: unknown): unknown {
  const resolved = value ?? fallback;
  return typeof resolved === 'function' ? (resolved as () => unknown)() : resolved;
}

function routed(handlers: Handlers = {}): jest.Mock {
  return jest.fn(async (path: string, options?: { method?: string }) => {
    if (path.startsWith(CATEGORIES)) return resolveHandler(handlers.categories, { data: CATEGORY_ROWS });
    if (path.startsWith(BANK)) return resolveHandler(handlers.transfer, ACCOUNT);
    if (options?.method === 'GET') return HISTORY_PAGE;
    return resolveHandler(handlers.post, contributionBody());
  });
}

function transportWith(request: jest.Mock): ContributionTransport {
  return { request } as unknown as ContributionTransport;
}

function renderScreen(
  principal: TierPrincipal | null = MEMBER,
  eligibleStandard = true,
  request: jest.Mock = routed(),
): jest.Mock {
  render(
    <ContributionsScreen
      client={transportWith(request)}
      principal={principal}
      eligibleStandard={eligibleStandard}
    />,
  );
  return request;
}

describe('ContributionsScreen visibility for excluded principals', () => {
  it('hides the feature for a Guest', () => {
    const { toJSON } = render(
      <ContributionsScreen
        client={transportWith(routed())}
        principal={{ tier: 'GUEST', churchId: 'church-a' }}
      />,
    );
    expect(toJSON()).toBeNull();
  });

  it('hides the feature without a principal or with a revoked one', () => {
    const missing = render(<ContributionsScreen client={transportWith(routed())} principal={null} />);
    expect(missing.toJSON()).toBeNull();
    const revoked = render(
      <ContributionsScreen
        client={transportWith(routed())}
        principal={{ tier: 'STANDARD_MEMBER', churchId: 'church-a', revoked: true }}
      />,
    );
    expect(revoked.toJSON()).toBeNull();
  });
});

describe('ContributionsScreen eligibility', () => {
  it('hides without a principal prop (defaults fail closed)', () => {
    const { toJSON } = render(<ContributionsScreen client={transportWith(routed())} />);
    expect(toJSON()).toBeNull();
  });

  it('hides a suspended member and an ineligible Standard Member', () => {
    const suspended = render(
      <ContributionsScreen
        client={transportWith(routed())}
        principal={{ tier: 'STANDARD_MEMBER', churchId: 'church-a', suspended: true }}
      />,
    );
    expect(suspended.toJSON()).toBeNull();
    const ineligible = render(
      <ContributionsScreen
        client={transportWith(routed())}
        principal={MEMBER}
        eligibleStandard={false}
      />,
    );
    expect(ineligible.toJSON()).toBeNull();
  });

  it('shows the tab for a Standard Member and a Verified Communicant', () => {
    renderScreen(MEMBER);
    expect(screen.getByTestId('contributions-screen')).toBeTruthy();
    renderScreen(COMMUNICANT, false);
    expect(screen.getByTestId('contributions-screen')).toBeTruthy();
  });
});

describe('ContributionsScreen categories', () => {
  it('loads the active categories into the form', async () => {
    renderScreen();
    expect(await screen.findByTestId('contribution-form-categories-item-7')).toBeTruthy();
  });

  it('shows the category error and retries', async () => {
    const load = jest
      .fn()
      .mockRejectedValueOnce(new Error('offline'))
      .mockResolvedValueOnce({ data: CATEGORY_ROWS });
    renderScreen(MEMBER, true, routed({ categories: load }));
    expect(await screen.findByTestId('contribution-form-categories-error')).toBeTruthy();
    fireEvent.press(screen.getByTestId('contribution-form-categories-error-action'));
    expect(await screen.findByTestId('contribution-form-categories-item-7')).toBeTruthy();
  });
});

describe('ContributionsScreen checkout', () => {
  it('submits the selected category and parsed amount', async () => {
    const request = renderScreen();
    fireEvent.press(await screen.findByTestId('contribution-form-categories-item-7'));
    fireEvent.changeText(screen.getByTestId('contribution-form-amount-input'), '12.50');
    fireEvent.press(screen.getByTestId('contribution-form-currency-NGN'));
    fireEvent.press(screen.getByTestId('contribution-form-submit'));
    await waitFor(() => {
      expect(request.mock.calls.some((call) => call[1]?.method === 'POST')).toBe(true);
    });
    const post = request.mock.calls.find((call) => call[1]?.method === 'POST');
    expect(JSON.parse(String(post?.[1]?.body))).toMatchObject({
      category_id: 7,
      amountMinor: 1250,
      currency: 'NGN',
      channel: 'PAYSTACK_CHECKOUT',
    });
  });

  it('stays inert until a category and a valid amount exist', async () => {
    renderScreen();
    await screen.findByTestId('contribution-form-categories-item-7');
    expect(screen.getByTestId('contribution-form-submit').props.accessibilityState).toEqual({
      disabled: true,
    });
  });
});

describe('ContributionsScreen submit denial', () => {
  it('shows the coded denial and no transfer block', async () => {
    const request = routed({
      post: () =>
        Promise.reject({ status: 403, code: 'AUTHZ_FORBIDDEN', message: 'Access denied' }),
    });
    renderScreen(MEMBER, true, request);
    fireEvent.press(await screen.findByTestId('contribution-form-categories-item-7'));
    fireEvent.changeText(screen.getByTestId('contribution-form-amount-input'), '5');
    fireEvent.press(screen.getByTestId('contribution-form-submit'));
    expect(await screen.findByTestId('contribution-form-submit-error')).toHaveTextContent(
      'Access denied (AUTHZ_FORBIDDEN)',
    );
    expect(screen.queryByTestId('contribution-transfer')).toBeNull();
  });
});

describe('ContributionsScreen dedicated account', () => {
  it('requests the virtual account after a bank-transfer intent', async () => {
    const request = renderScreen(
      MEMBER,
      true,
      routed({ post: contributionBody('DEDICATED_VIRTUAL_ACCOUNT') }),
    );
    fireEvent.press(await screen.findByTestId('contribution-form-categories-item-7'));
    fireEvent.changeText(screen.getByTestId('contribution-form-amount-input'), '5');
    fireEvent.press(screen.getByTestId('contribution-form-channel-DEDICATED_VIRTUAL_ACCOUNT'));
    fireEvent.press(screen.getByTestId('contribution-form-submit'));
    expect(await screen.findByTestId('contribution-transfer-number')).toHaveTextContent('0123456789');
    expect(request.mock.calls.some((call) => String(call[0]).endsWith(BANK))).toBe(true);
  });

  it('shows a transfer error when the account request fails', async () => {
    const request = routed({
      post: contributionBody('DEDICATED_VIRTUAL_ACCOUNT'),
      transfer: () => Promise.reject(new Error('offline')),
    });
    renderScreen(MEMBER, true, request);
    fireEvent.press(await screen.findByTestId('contribution-form-categories-item-7'));
    fireEvent.changeText(screen.getByTestId('contribution-form-amount-input'), '5');
    fireEvent.press(screen.getByTestId('contribution-form-channel-DEDICATED_VIRTUAL_ACCOUNT'));
    fireEvent.press(screen.getByTestId('contribution-form-submit'));
    expect(await screen.findByTestId('contribution-form-transfer-error')).toHaveTextContent(
      'Network unavailable. Check your connection and try again.',
    );
  });
});

describe('ContributionsScreen failure resilience', () => {
  it('keeps the screen and its testID mounted when every fetch fails', async () => {
    const failing = jest.fn().mockRejectedValue(new Error('offline'));
    renderScreen(MEMBER, true, failing);
    expect(screen.getByTestId('contributions-screen')).toBeTruthy();
    expect(screen.getByTestId('contributions-surface')).toBeTruthy();
    expect(await screen.findByTestId('contribution-form-categories-error')).toBeTruthy();
  });

  it('keeps the screen mounted while a startup fetch never resolves', () => {
    const hanging = jest.fn(() => new Promise<never>(() => {}));
    renderScreen(MEMBER, true, hanging);
    expect(screen.getByTestId('contributions-screen')).toBeTruthy();
    expect(screen.getByTestId('contribution-form-categories-loading')).toBeTruthy();
  });

  it('renders the history error surface when the history read fails', async () => {
    const failing = jest.fn().mockRejectedValue(new Error('offline'));
    renderScreen(MEMBER, true, failing);
    fireEvent.press(screen.getByTestId('contributions-tab-history'));
    expect(await screen.findByTestId('history-list-error')).toBeTruthy();
  });
});
