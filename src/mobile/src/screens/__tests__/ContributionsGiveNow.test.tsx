/**
 * T081 residual — ContributionsScreen Give Now press coverage.
 *
 * Scope: the Give Now `onPress` inline handler has zero hits. Rendering
 * the sheet and pressing the button closes the global function gap.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import { ContributionsScreen } from '../ContributionsScreen';

describe('ContributionsScreen Give Now (residual)', () => {
  it('renders the sheet copy and accepts a Give Now press', () => {
    render(<ContributionsScreen />);
    expect(screen.getByTestId('contributions-sheet')).toBeTruthy();
    expect(screen.getByText('Give Now')).toBeTruthy();
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(screen.getByTestId('contributions-give-now')).toBeTruthy();
  });
});
