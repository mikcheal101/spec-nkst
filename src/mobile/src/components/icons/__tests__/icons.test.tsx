/**
 * T081-C mobile global-coverage slice: icon render coverage.
 *
 * Covers every typed icon (Alert, Check, Church, Lock, User) plus both
 * sides of the `IconBase` decorative branch:
 *   - default render (default testID, default label, default size/color)
 *   - custom size / color / testID / accessibleLabel props
 *   - decorative override in both directions
 *
 * Meaningful icons expose role "image" plus a label; decorative icons hide
 * from assistive technology. LockIcon defaults to decorative.
 */

import { render, screen } from '@testing-library/react-native';

import { AlertIcon } from '../AlertIcon';
import { CheckIcon } from '../CheckIcon';
import { ChurchIcon } from '../ChurchIcon';
import { IconBase } from '../IconBase';
import { LockIcon } from '../LockIcon';
import { UserIcon } from '../UserIcon';

describe('AlertIcon', () => {
  it('renders the meaningful default (role image plus Error label)', () => {
    render(<AlertIcon />);
    const el = screen.getByTestId('icon-alert');
    expect(el).toBeTruthy();
    expect(el.props.accessible).toBe(true);
    expect(el.props.accessibilityRole).toBe('image');
    expect(el.props.accessibilityLabel).toBe('Error');
  });

  it('honours custom size, color, testID, and label', () => {
    render(<AlertIcon size={32} color="#ff0000" testID="alert-custom" accessibleLabel="Custom alert" />);
    const el = screen.getByTestId('alert-custom');
    expect(el).toBeTruthy();
    expect(el.props.accessibilityLabel).toBe('Custom alert');
    expect(el.props.style.width).toBe(32);
    expect(el.props.style.height).toBe(32);
    expect(el.props.style.borderColor).toBe('#ff0000');
  });

  it('hides from assistive technology when decorative', () => {
    render(<AlertIcon decorative testID="alert-decorative" />);
    const el = screen.getByTestId('alert-decorative', { includeHiddenElements: true });
    expect(el.props.accessible).toBe(false);
    expect(el.props.accessibilityElementsHidden).toBe(true);
    expect(el.props.importantForAccessibility).toBe('no-hide-descendants');
  });
});

describe('CheckIcon', () => {
  it('renders the meaningful default (role image plus Confirmed label)', () => {
    render(<CheckIcon />);
    const el = screen.getByTestId('icon-check');
    expect(el).toBeTruthy();
    expect(el.props.accessible).toBe(true);
    expect(el.props.accessibilityRole).toBe('image');
    expect(el.props.accessibilityLabel).toBe('Confirmed');
  });

  it('honours custom size, color, testID, and label', () => {
    render(<CheckIcon size={16} color="#00ff00" testID="check-custom" accessibleLabel="Selected" />);
    const el = screen.getByTestId('check-custom');
    expect(el).toBeTruthy();
    expect(el.props.accessibilityLabel).toBe('Selected');
    expect(el.props.style.width).toBe(16);
    expect(el.props.style.height).toBe(16);
    expect(el.props.style.borderColor).toBe('#00ff00');
  });

  it('hides from assistive technology when decorative', () => {
    render(<CheckIcon decorative testID="check-decorative" />);
    const el = screen.getByTestId('check-decorative', { includeHiddenElements: true });
    expect(el.props.accessible).toBe(false);
    expect(el.props.accessibilityElementsHidden).toBe(true);
  });
});

describe('ChurchIcon', () => {
  it('renders the meaningful default (role image plus Church label)', () => {
    render(<ChurchIcon />);
    const el = screen.getByTestId('icon-church');
    expect(el).toBeTruthy();
    expect(el.props.accessible).toBe(true);
    expect(el.props.accessibilityRole).toBe('image');
    expect(el.props.accessibilityLabel).toBe('Church');
  });

  it('honours custom size, color, testID, and label', () => {
    render(<ChurchIcon size={40} color="#0000ff" testID="church-custom" accessibleLabel="Parish" />);
    const el = screen.getByTestId('church-custom');
    expect(el).toBeTruthy();
    expect(el.props.accessibilityLabel).toBe('Parish');
    expect(el.props.style.width).toBe(40);
    expect(el.props.style.height).toBe(40);
    expect(el.props.style.borderColor).toBe('#0000ff');
  });

  it('hides from assistive technology when decorative', () => {
    render(<ChurchIcon decorative testID="church-decorative" />);
    const el = screen.getByTestId('church-decorative', { includeHiddenElements: true });
    expect(el.props.accessible).toBe(false);
    expect(el.props.accessibilityElementsHidden).toBe(true);
  });
});

describe('UserIcon', () => {
  it('renders the meaningful default (role image plus Username label)', () => {
    render(<UserIcon />);
    const el = screen.getByTestId('icon-user');
    expect(el).toBeTruthy();
    expect(el.props.accessible).toBe(true);
    expect(el.props.accessibilityRole).toBe('image');
    expect(el.props.accessibilityLabel).toBe('Username');
  });

  it('honours custom size, color, testID, and label', () => {
    render(<UserIcon size={20} color="#123456" testID="user-custom" accessibleLabel="Account" />);
    const el = screen.getByTestId('user-custom');
    expect(el).toBeTruthy();
    expect(el.props.accessibilityLabel).toBe('Account');
    expect(el.props.style.width).toBe(20);
    expect(el.props.style.height).toBe(20);
    expect(el.props.style.borderColor).toBe('#123456');
  });

  it('hides from assistive technology when decorative', () => {
    render(<UserIcon decorative testID="user-decorative" />);
    const el = screen.getByTestId('user-decorative', { includeHiddenElements: true });
    expect(el.props.accessible).toBe(false);
    expect(el.props.accessibilityElementsHidden).toBe(true);
  });
});

describe('LockIcon', () => {
  it('renders the decorative default (hidden from assistive technology)', () => {
    render(<LockIcon />);
    const el = screen.getByTestId('icon-lock', { includeHiddenElements: true });
    expect(el).toBeTruthy();
    expect(el.props.accessible).toBe(false);
    expect(el.props.accessibilityElementsHidden).toBe(true);
    expect(el.props.importantForAccessibility).toBe('no-hide-descendants');
  });

  it('honours custom size, color, and testID while staying decorative', () => {
    render(<LockIcon size={28} color="#999999" testID="lock-custom" />);
    const el = screen.getByTestId('lock-custom', { includeHiddenElements: true });
    expect(el).toBeTruthy();
    expect(el.props.accessible).toBe(false);
    expect(el.props.style.width).toBe(28);
    expect(el.props.style.height).toBe(28);
    expect(el.props.style.borderColor).toBe('#999999');
  });

  it('exposes a label when explicitly marked meaningful', () => {
    render(<LockIcon decorative={false} accessibleLabel="Password" testID="lock-meaningful" />);
    const el = screen.getByTestId('lock-meaningful');
    expect(el.props.accessible).toBe(true);
    expect(el.props.accessibilityRole).toBe('image');
    expect(el.props.accessibilityLabel).toBe('Password');
  });
});

describe('IconBase defaults', () => {
  it('falls back to the default 24pt size and navy outline', () => {
    render(
      <IconBase decorative={false} accessibleLabel="Base" testID="icon-base-default" />,
    );
    const el = screen.getByTestId('icon-base-default');
    expect(el.props.style.width).toBe(24);
    expect(el.props.style.height).toBe(24);
    expect(el.props.style.borderColor).toBe('#0b2545');
  });
});
