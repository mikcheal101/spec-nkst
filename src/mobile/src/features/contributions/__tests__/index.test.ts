/**
 * The contributions feature entry point: composition code imports the screen
 * from the feature root, never from its internals.
 *
 * Runner: Jest. Strict TS: no `any`.
 */

import { ContributionsScreen } from '..';

describe('contributions entry point', () => {
  it('exports the screen', () => {
    expect(typeof ContributionsScreen).toBe('function');
  });
});
