/**
 * Contribution form draft reducer: every field action, clear, and the
 * unknown-action guard.
 *
 * Runner: Jest. Strict TS: no `any`.
 */

import {
  INITIAL_CONTRIBUTION_FORM,
  contributionFormReducer,
  type ContributionFormAction,
} from '../hooks/contributionFormState';

describe('contributionFormReducer', () => {
  it('applies each field action', () => {
    const actions: readonly ContributionFormAction[] = [
      { type: 'category', value: '7' },
      { type: 'amount', value: '12.50' },
      { type: 'currency', value: 'USD' },
      { type: 'channel', value: 'DEDICATED_VIRTUAL_ACCOUNT' },
    ];
    expect(actions.reduce(contributionFormReducer, INITIAL_CONTRIBUTION_FORM)).toEqual({
      categoryId: '7',
      amount: '12.50',
      currency: 'USD',
      channel: 'DEDICATED_VIRTUAL_ACCOUNT',
    });
  });

  it('clears the draft and ignores an unknown action', () => {
    const filled = contributionFormReducer(INITIAL_CONTRIBUTION_FORM, {
      type: 'amount',
      value: '5',
    });
    const unknown = { type: 'unknown' } as unknown as ContributionFormAction;
    expect(contributionFormReducer(filled, unknown)).toBe(filled);
    expect(contributionFormReducer(filled, { type: 'clear' })).toEqual(INITIAL_CONTRIBUTION_FORM);
  });
});
