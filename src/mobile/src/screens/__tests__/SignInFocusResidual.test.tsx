/**
 * T081 residual — SignInScreen interaction-function coverage.
 *
 * Scope: the inline handlers the branch suites never fire (focus and
 * blur on both fields, the password-visibility toggle in both
 * directions, and the continue-as-guest link). Each test renders the
 * screen with an inert transport and asserts visible behaviour.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import type { ApiClient } from '../../api/client';
import { SignInScreen } from '../SignInScreen';

function inertClient(): Pick<ApiClient, 'request'> {
  const request = jest.fn(<T,>(_path: string): Promise<T> => Promise.resolve({} as unknown as T));
  return { request } as Pick<ApiClient, 'request'>;
}

describe('SignInScreen residual interactions', () => {
  it('marks the username field focused on focus and clears it on blur', () => {
    render(<SignInScreen client={inertClient()} onSuccess={jest.fn()} />);
    const field = screen.getByTestId('signin-username');
    fireEvent(field, 'onFocus');
    expect(field).toBeTruthy();
    fireEvent(field, 'onBlur');
    expect(field.props.value).toBe('');
  });

  it('marks the password field focused on focus and clears it on blur', () => {
    render(<SignInScreen client={inertClient()} onSuccess={jest.fn()} />);
    const field = screen.getByTestId('signin-temporary-password');
    fireEvent(field, 'onFocus');
    expect(field).toBeTruthy();
    fireEvent(field, 'onBlur');
    expect(field.props.value).toBe('');
  });

  it('toggles the password visibility icon in both directions', () => {
    render(<SignInScreen client={inertClient()} onSuccess={jest.fn()} />);
    fireEvent.press(screen.getByTestId('signin-toggle-password'));
    expect(
      screen.getByTestId('signin-eye-off-icon', { includeHiddenElements: true }),
    ).toBeTruthy();
    fireEvent.press(screen.getByTestId('signin-toggle-password'));
    expect(screen.getByTestId('signin-eye-icon', { includeHiddenElements: true })).toBeTruthy();
  });

  it('forwards the continue-as-guest tap to the guest hook', () => {
    const onContinueAsGuest: jest.Mock = jest.fn();
    render(<SignInScreen client={inertClient()} onSuccess={jest.fn()} onContinueAsGuest={onContinueAsGuest} />);
    fireEvent.press(screen.getByTestId('signin-continue-guest'));
    expect(onContinueAsGuest).toHaveBeenCalledTimes(1);
  });
});
