/**
 * T081 residual — ForcedRotationScreen interaction-function coverage.
 *
 * Scope: the inline handlers the branch suites never fire (focus and
 * blur on all three password fields plus the eye toggles). Toggling
 * every field also renders `EyeOffIcon`, which lifts icon coverage.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import type { ApiClient } from '../../api/client';
import { ForcedRotationScreen } from '../ForcedRotationScreen';

function inertClient(): Pick<ApiClient, 'request'> {
  const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
  return { request } as Pick<ApiClient, 'request'>;
}

describe('ForcedRotationScreen residual interactions', () => {
  it('focuses and blurs the temporary password field', () => {
    render(<ForcedRotationScreen client={inertClient()} onSuccess={jest.fn()} />);
    const field = screen.getByTestId('rotation-current-password');
    fireEvent(field, 'onFocus');
    expect(field).toBeTruthy();
    fireEvent(field, 'onBlur');
    expect(field.props.value).toBe('');
  });

  it('focuses and blurs the new password field', () => {
    render(<ForcedRotationScreen client={inertClient()} onSuccess={jest.fn()} />);
    const field = screen.getByTestId('rotation-new-password');
    fireEvent(field, 'onFocus');
    expect(field).toBeTruthy();
    fireEvent(field, 'onBlur');
    expect(field.props.value).toBe('');
  });

  it('focuses and blurs the confirm password field', () => {
    render(<ForcedRotationScreen client={inertClient()} onSuccess={jest.fn()} />);
    const field = screen.getByTestId('rotation-confirm-password');
    fireEvent(field, 'onFocus');
    expect(field).toBeTruthy();
    fireEvent(field, 'onBlur');
    expect(field.props.value).toBe('');
  });

  it('toggles visibility on every password field', () => {
    render(<ForcedRotationScreen client={inertClient()} onSuccess={jest.fn()} />);
    fireEvent.press(screen.getByTestId('rotation-toggle-current'));
    fireEvent.press(screen.getByTestId('rotation-toggle-new'));
    fireEvent.press(screen.getByTestId('rotation-toggle-confirm'));
    expect(screen.getByTestId('rotation-toggle-current-icon', { includeHiddenElements: true })).toBeTruthy();
    expect(screen.getByTestId('rotation-toggle-new-icon', { includeHiddenElements: true })).toBeTruthy();
    expect(screen.getByTestId('rotation-toggle-confirm-icon', { includeHiddenElements: true })).toBeTruthy();
  });
});
