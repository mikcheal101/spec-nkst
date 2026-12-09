/**
 * T081 residual — EyeOffIcon render coverage.
 *
 * Scope: `EyeOffIcon` is the only icon with zero function hits. These
 * tests render it with defaults and with custom props so the global
 * function counter passes the 95 gate.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { render, screen } from '@testing-library/react-native';

import { EyeOffIcon } from '../EyeOffIcon';

describe('EyeOffIcon residual', () => {
  it('renders the meaningful default (role image plus Hide password label)', () => {
    render(<EyeOffIcon />);
    const el = screen.getByTestId('icon-eye-off');
    expect(el).toBeTruthy();
    expect(el.props.accessible).toBe(true);
    expect(el.props.accessibilityRole).toBe('image');
    expect(el.props.accessibilityLabel).toBe('Hide password');
  });

  it('honours custom size, color, testID, and label', () => {
    render(
      <EyeOffIcon size={20} color="#112233" testID="eye-off-custom" accessibleLabel="Conceal" />,
    );
    const el = screen.getByTestId('eye-off-custom');
    expect(el).toBeTruthy();
    expect(el.props.accessibilityLabel).toBe('Conceal');
    expect(el.props.style.width).toBe(20);
    expect(el.props.style.height).toBe(20);
    expect(el.props.style.borderColor).toBe('#112233');
  });

  it('hides from assistive technology when decorative', () => {
    render(<EyeOffIcon decorative testID="eye-off-decorative" />);
    const el = screen.getByTestId('eye-off-decorative', { includeHiddenElements: true });
    expect(el.props.accessible).toBe(false);
    expect(el.props.accessibilityElementsHidden).toBe(true);
  });
});
