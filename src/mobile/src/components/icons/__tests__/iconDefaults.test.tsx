/**
 * T081 icon defaults: the Bell/Eye icons and the triangle/circle variants
 * render their catalog labels, default paint, and accent layers when the
 * caller passes no props. Also covers the generic `icon` id fallback.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { render, screen } from '@testing-library/react-native';

import { AlertTriangleIcon } from '../AlertIcon';
import { BellIcon } from '../BellIcon';
import { CheckCircleIcon } from '../CheckIcon';
import { EyeIcon } from '../EyeIcon';
import { DEFAULT_ICON_COLOR, IconBase } from '../IconBase';

describe('BellIcon defaults', () => {
  it('renders a meaningful 24pt bell with the catalog label', () => {
    render(<BellIcon />);
    const el = screen.getByTestId('icon-bell');
    expect(el.props.accessible).toBe(true);
    expect(el.props.accessibilityRole).toBe('image');
    expect(el.props.accessibilityLabel).toBe('Notifications');
    expect(el.props.style.width).toBe(24);
    expect(el.props.style.height).toBe(24);
    expect(el.props.style.borderColor).toBe(DEFAULT_ICON_COLOR);
  });

  it('renders both bell glyphs as outline strokes', () => {
    render(<BellIcon />);
    for (const suffix of ['path-0', 'path-1']) {
      const glyph = screen.getByTestId(`icon-bell-${suffix}`, { includeHiddenElements: true });
      expect(glyph.props.style.borderColor).toBe(DEFAULT_ICON_COLOR);
      expect(glyph.props.style.backgroundColor).toBe('transparent');
    }
  });
});

describe('EyeIcon defaults', () => {
  it('renders a meaningful eye with the show-password label and two glyphs', () => {
    render(<EyeIcon />);
    const el = screen.getByTestId('icon-eye');
    expect(el.props.accessibilityLabel).toBe('Show password');
    expect(el.props.style.width).toBe(24);
    expect(screen.getByTestId('icon-eye-path-0', { includeHiddenElements: true })).toBeTruthy();
    expect(screen.getByTestId('icon-eye-path-1', { includeHiddenElements: true })).toBeTruthy();
  });
});

describe('filled variants', () => {
  it('paints the alert triangle with the accent exclamation', () => {
    render(<AlertTriangleIcon />);
    const frame = screen.getByTestId('icon-alert-triangle');
    expect(frame.props.accessibilityLabel).toBe('Warning');
    const triangle = screen.getByTestId('icon-alert-triangle-path-0', { includeHiddenElements: true });
    expect(triangle.props.style.backgroundColor).toBe(DEFAULT_ICON_COLOR);
    const accent = screen.getByTestId('icon-alert-triangle-accent-0', { includeHiddenElements: true });
    expect(accent.props.style.borderColor).toBe('#ffffff');
    expect(accent.props.style.backgroundColor).toBe('transparent');
  });

  it('paints the check circle with the accent check', () => {
    render(<CheckCircleIcon />);
    expect(screen.getByTestId('icon-check-circle').props.accessibilityLabel).toBe('Success');
    expect(screen.getByTestId('icon-check-circle-path-0', { includeHiddenElements: true }).props.style.backgroundColor).toBe(
      DEFAULT_ICON_COLOR,
    );
    expect(screen.getByTestId('icon-check-circle-accent-0', { includeHiddenElements: true }).props.style.borderColor).toBe(
      '#ffffff',
    );
  });
});

describe('IconBase fallbacks', () => {
  it('uses the generic id for glyphs when no testID is supplied', () => {
    render(<IconBase decorative={false} accessibleLabel="Generic" paths={['M0 0']} />);
    expect(screen.getByLabelText('Generic')).toBeTruthy();
    expect(screen.getByTestId('icon-path-0', { includeHiddenElements: true })).toBeTruthy();
  });
});
