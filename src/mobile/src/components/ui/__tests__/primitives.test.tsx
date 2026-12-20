/**
 * Shared mobile UI primitive tests (T007, extended by T108).
 *
 * Covers the predictable props of FormField, ClearAction, ActionBar, Badge,
 * Icon, and StatusState: rendering, callbacks, disabled states, accessible
 * roles and labels, touch targets, and theme-token fills.
 * Runner: Jest + React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import {
  ActionBar,
  Badge,
  ClearAction,
  FormField,
  Icon,
  MIN_TOUCH_TARGET,
  StatusState,
} from '..';
import { badge as badgeFills, colors } from '../../../theme/tokens';

function flatStyle(style: unknown): Record<string, unknown> {
  if (Array.isArray(style)) return Object.assign({}, ...style) as Record<string, unknown>;
  return (style ?? {}) as Record<string, unknown>;
}

describe('FormField', () => {
  it('renders the label and forwards text changes', () => {
    const onChangeText = jest.fn();
    render(<FormField label="Username" value="" onChangeText={onChangeText} testID="username" />);
    expect(screen.getByText('Username')).toBeTruthy();
    const input = screen.getByTestId('username-input');
    expect(input.props.accessibilityLabel).toBe('Username');
    fireEvent.changeText(input, 'ada');
    expect(onChangeText).toHaveBeenCalledWith('ada');
  });

  it('shows the error message as an alert', () => {
    render(
      <FormField label="Phone" value="" onChangeText={jest.fn()} error="Phone is required." testID="phone" />,
    );
    expect(screen.getByTestId('phone-error').props.accessibilityRole).toBe('alert');
    expect(screen.getByText('Phone is required.')).toBeTruthy();
  });
});

describe('FormField clear action', () => {
  it('renders the clear action only for a clearable, filled, editable field', () => {
    const onClear = jest.fn();
    const { rerender } = render(
      <FormField label="Email" value="" onChangeText={jest.fn()} onClear={onClear} testID="email" />,
    );
    expect(screen.queryByTestId('email-clear')).toBeNull();
    rerender(<FormField label="Email" value="a@b.co" onChangeText={jest.fn()} onClear={onClear} testID="email" />);
    fireEvent.press(screen.getByTestId('email-clear'));
    expect(onClear).toHaveBeenCalledTimes(1);
    rerender(<FormField label="Email" value="a@b.co" onChangeText={jest.fn()} testID="email" />);
    expect(screen.queryByTestId('email-clear')).toBeNull();
    rerender(
      <FormField
        label="Email"
        value="a@b.co"
        onChangeText={jest.fn()}
        onClear={onClear}
        editable={false}
        testID="email"
      />,
    );
    expect(screen.queryByTestId('email-clear')).toBeNull();
  });
});

describe('FormField states', () => {
  it('marks the input disabled when not editable', () => {
    render(
      <FormField label="Address" value="1 Main St" onChangeText={jest.fn()} editable={false} testID="address" />,
    );
    expect(screen.getByTestId('address-input').props.accessibilityState).toEqual({ disabled: true });
  });

  it('uses the default test identifier prefix', () => {
    render(<FormField label="City" value="" onChangeText={jest.fn()} />);
    expect(screen.getByTestId('form-field')).toBeTruthy();
    expect(screen.getByTestId('form-field-input')).toBeTruthy();
  });
});

describe('ClearAction', () => {
  it('exposes a named button and fires on press', () => {
    const onPress = jest.fn();
    render(<ClearAction fieldLabel="Username" onPress={onPress} testID="clear-username" />);
    const button = screen.getByTestId('clear-username');
    expect(button.props.accessibilityRole).toBe('button');
    expect(button.props.accessibilityLabel).toBe('Clear Username');
    fireEvent.press(button);
    expect(onPress).toHaveBeenCalledTimes(1);
  });

  it('meets the 44x44 touch target and reports the disabled state', () => {
    render(<ClearAction onPress={jest.fn()} disabled testID="clear-disabled" />);
    const button = screen.getByTestId('clear-disabled');
    const flat = flatStyle(button.props.style);
    expect(flat.minWidth).toBe(MIN_TOUCH_TARGET);
    expect(flat.minHeight).toBe(MIN_TOUCH_TARGET);
    expect(button.props.accessibilityState).toEqual({ disabled: true });
  });

  it('uses the default test identifier', () => {
    render(<ClearAction onPress={jest.fn()} />);
    expect(screen.getByTestId('clear-action')).toBeTruthy();
  });
});

describe('ActionBar', () => {
  it('renders each provided action and routes presses', () => {
    const onPrimary = jest.fn();
    const onSecondary = jest.fn();
    const onDestructive = jest.fn();
    render(
      <ActionBar
        primary={{ label: 'Save', onPress: onPrimary }}
        secondary={{ label: 'Cancel', onPress: onSecondary }}
        destructive={{ label: 'Delete', onPress: onDestructive }}
      />,
    );
    fireEvent.press(screen.getByTestId('action-bar-primary'));
    fireEvent.press(screen.getByTestId('action-bar-secondary'));
    fireEvent.press(screen.getByTestId('action-bar-destructive'));
    expect(onPrimary).toHaveBeenCalledTimes(1);
    expect(onSecondary).toHaveBeenCalledTimes(1);
    expect(onDestructive).toHaveBeenCalledTimes(1);
  });
});

describe('ActionBar edge cases', () => {
  it('renders nothing without actions', () => {
    const { toJSON } = render(<ActionBar />);
    expect(toJSON()).toBeNull();
  });

  it('marks a disabled action and honours a custom testID', () => {
    render(
      <ActionBar
        primary={{ label: 'Save', onPress: jest.fn(), disabled: true, testID: 'save-action' }}
        testID="editor-bar"
      />,
    );
    expect(screen.getByTestId('editor-bar')).toBeTruthy();
    expect(screen.getByTestId('save-action').props.accessibilityState).toEqual({ disabled: true });
  });
});

describe('Badge', () => {
  it('renders a neutral badge by default', () => {
    render(<Badge label="Draft" />);
    expect(screen.getByText('Draft')).toBeTruthy();
    expect(flatStyle(screen.getByTestId('badge').props.style).backgroundColor).toBe(colors.surfaceMuted);
  });

  it('paints semantic tones from theme tokens', () => {
    render(<Badge label="Paid" tone="success" testID="badge-paid" />);
    expect(flatStyle(screen.getByTestId('badge-paid').props.style).backgroundColor).toBe(badgeFills.success);
    expect(flatStyle(screen.getByTestId('badge-paid-label').props.style).color).toBe(colors.success);
  });
});

describe('Icon', () => {
  it('resolves a named glyph from the shared icon set', () => {
    render(<Icon name="church" />);
    expect(screen.getByTestId('icon-church', { includeHiddenElements: true })).toBeTruthy();
  });

  it('is decorative by default and meaningful when labelled', () => {
    render(<Icon name="check" testID="icon-default" />);
    expect(screen.getByTestId('icon-default', { includeHiddenElements: true }).props.accessible).toBe(false);
    render(<Icon name="check" accessibleLabel="Done" testID="icon-meaningful" />);
    const meaningful = screen.getByTestId('icon-meaningful');
    expect(meaningful.props.accessibilityRole).toBe('image');
    expect(meaningful.props.accessibilityLabel).toBe('Done');
  });
});

describe('StatusState', () => {
  it('renders the loading state with a spinner', () => {
    render(<StatusState state="loading" />);
    expect(screen.getByTestId('status-state-spinner')).toBeTruthy();
    expect(screen.getByText('Loading')).toBeTruthy();
  });

  it('renders an error alert and only wires the action when both props exist', () => {
    const onAction = jest.fn();
    const { rerender } = render(<StatusState state="error" actionLabel="Try again" />);
    expect(screen.getByTestId('status-state-title').props.accessibilityRole).toBe('alert');
    expect(screen.queryByTestId('status-state-action')).toBeNull();
    rerender(<StatusState state="error" actionLabel="Try again" onAction={onAction} />);
    fireEvent.press(screen.getByTestId('status-state-action'));
    expect(onAction).toHaveBeenCalledTimes(1);
  });

  it('renders empty defaults and honours copy overrides', () => {
    render(<StatusState state="empty" title="No announcements" message="Check back later." />);
    expect(screen.getByText('No announcements')).toBeTruthy();
    expect(screen.getByText('Check back later.')).toBeTruthy();
  });

  it('renders the success glyph and no glyph for info', () => {
    const { rerender } = render(<StatusState state="success" />);
    expect(screen.getByTestId('status-state-icon', { includeHiddenElements: true })).toBeTruthy();
    rerender(<StatusState state="info" />);
    expect(screen.getByText('Information')).toBeTruthy();
    expect(screen.queryByTestId('status-state-icon')).toBeNull();
  });
});

describe('FormField gaps (T108)', () => {
  it('hides the error line when error is null', () => {
    render(<FormField label="Nick" value="a" onChangeText={jest.fn()} error={null} testID="nick" />);
    expect(screen.queryByTestId('nick-error')).toBeNull();
  });
  it('passes input props through to the TextInput', () => {
    render(
      <FormField label="PIN" value="" onChangeText={jest.fn()} secureTextEntry keyboardType="numeric" placeholder="1234" testID="pin" />,
    );
    const input = screen.getByTestId('pin-input');
    expect(input.props.secureTextEntry).toBe(true);
    expect(input.props.keyboardType).toBe('numeric');
    expect(input.props.placeholder).toBe('1234');
  });
});
describe('ActionBar gaps (T108)', () => {
  it('exposes role, label, and 44px target per button', () => {
    render(<ActionBar primary={{ label: 'Save', onPress: jest.fn() }} secondary={{ label: 'Back', onPress: jest.fn() }} />);
    const want: Record<string, string> = { 'action-bar-primary': 'Save', 'action-bar-secondary': 'Back' };
    for (const [id, label] of Object.entries(want)) {
      const btn = screen.getByTestId(id);
      expect(btn.props.accessibilityRole).toBe('button');
      expect(btn.props.accessibilityLabel).toBe(label);
      const flat = flatStyle(btn.props.style);
      expect(flat.minWidth).toBe(MIN_TOUCH_TARGET);
      expect(flat.minHeight).toBe(MIN_TOUCH_TARGET);
    }
  });
});
describe('Badge gaps (T108)', () => {
  it('paints warning, danger, and info tones with text role', () => {
    const cases = [
      ['warning', badgeFills.warning, colors.warning],
      ['danger', badgeFills.danger, colors.destructive],
      ['info', badgeFills.info, colors.info],
    ] as const;
    for (const [tone, fill, text] of cases) {
      const id = `badge-${tone}`;
      const { unmount } = render(<Badge label={tone} tone={tone} testID={id} />);
      expect(screen.getByTestId(id).props.accessibilityRole).toBe('text');
      expect(flatStyle(screen.getByTestId(id).props.style).backgroundColor).toBe(fill);
      expect(flatStyle(screen.getByTestId(`${id}-label`).props.style).color).toBe(text);
      unmount();
    }
  });
});
describe('Icon gaps (T108)', () => {
  it('passes size and color through, honours decorative override', () => {
    render(<Icon name="bell" size={32} color="#123456" testID="icon-sized" />);
    const sized = screen.getByTestId('icon-sized', { includeHiddenElements: true });
    expect(sized.props.style.width).toBe(32);
    expect(sized.props.style.height).toBe(32);
    expect(sized.props.style.borderColor).toBe('#123456');
    render(<Icon name="bell" accessibleLabel="Alerts" decorative testID="icon-deco" />);
    expect(screen.getByTestId('icon-deco', { includeHiddenElements: true }).props.accessible).toBe(false);
  });
});
describe('StatusState gaps (T108)', () => {
  it('propagates a custom testID prefix and hides an empty message', () => {
    render(<StatusState state="empty" message="" testID="custom" />);
    expect(screen.getByTestId('custom')).toBeTruthy();
    expect(screen.getByTestId('custom-title')).toBeTruthy();
    expect(screen.queryByTestId('custom-message')).toBeNull();
  });
});
