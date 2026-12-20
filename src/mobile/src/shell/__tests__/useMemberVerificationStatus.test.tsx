/**
 * Shell verification-status loader: member-scoped read, fail-closed mapping,
 * no request without a session, and cancellation after unmount.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { act, renderHook, waitFor } from '@testing-library/react-native';

import type { ApiClient } from '../../api/client';
import {
  useMemberVerificationStatus,
  VERIFICATION_STATUS_PATH,
} from '../useMemberVerificationStatus';

function client(request: jest.Mock): ApiClient {
  return { request } as unknown as ApiClient;
}

describe('useMemberVerificationStatus', () => {
  it('reads the member verification status once a session exists', async () => {
    const request = jest.fn().mockResolvedValue({ status: 'verified', churchId: 3 });
    const onStatus = jest.fn();
    renderHook(() => useMemberVerificationStatus(client(request), true, onStatus));
    await waitFor(() => expect(onStatus).toHaveBeenCalledWith('verified'));
    expect(request).toHaveBeenCalledWith(VERIFICATION_STATUS_PATH);
  });

  it('does not read while no session exists', () => {
    const request = jest.fn();
    renderHook(() => useMemberVerificationStatus(client(request), false, jest.fn()));
    expect(request).not.toHaveBeenCalled();
  });

  it('fails closed on unknown values and on denied reads', async () => {
    const unknown = jest.fn();
    const denied = jest.fn();
    renderHook(() => useMemberVerificationStatus(
      client(jest.fn().mockResolvedValue({ status: 'super_admin' })), true, unknown));
    renderHook(() => useMemberVerificationStatus(
      client(jest.fn().mockRejectedValue({ status: 403 })), true, denied));
    await waitFor(() => expect(unknown).toHaveBeenCalledWith(null));
    await waitFor(() => expect(denied).toHaveBeenCalledWith(null));
  });

  it('does not store a result after unmount', async () => {
    const request = jest.fn().mockResolvedValue({ status: 'verified' });
    const onStatus = jest.fn();
    const { unmount } = renderHook(
      () => useMemberVerificationStatus(client(request), true, onStatus));
    unmount();
    await act(async () => { await Promise.resolve(); });
    expect(request).toHaveBeenCalled();
    expect(onStatus).not.toHaveBeenCalled();
  });
});
