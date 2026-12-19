/**
 * T133 profile save gating: a save is refused until one profile read
 * succeeded, and a late read never overwrites fields a save already adopted.
 * Split from the container suites so each file stays under the 300-line test
 * ceiling.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { act, renderHook, waitFor } from '@testing-library/react-native';

import { type MemberProfile, type ProfileRequest } from '../../api/profileApi';
import { PROFILE_NOT_LOADED_MESSAGE } from '../profileContainerModel';
import { useMemberProfileContainer } from '../useMemberProfileContainer';

const PROFILE: MemberProfile = {
  id: 7,
  firstName: 'Ada',
  lastName: 'Okafor',
  memberClass: 'ADULT',
  role: 'MEMBER',
  churchId: 3,
  status: 'ACTIVE',
  phone: '2348012345678',
  email: 'ada@example.com',
  address: '12 Broad Street',
  photoId: null,
};

const UPDATED: MemberProfile = { ...PROFILE, phone: '2348099999999' };

type RequestHandler = (
  path: string,
  options?: { method?: string; body?: string | FormData },
) => Promise<unknown>;

function clientOf(handler: RequestHandler): ProfileRequest {
  return { request: jest.fn(handler) as unknown as ProfileRequest['request'] };
}

function requestOf(client: ProfileRequest): jest.Mock {
  return client.request as unknown as jest.Mock;
}

function patchCalls(client: ProfileRequest): unknown[][] {
  return requestOf(client).mock.calls.filter((call) => call[1]?.method === 'PATCH');
}

function deferred<T>(): {
  promise: Promise<T>;
  resolve: (value: T) => void;
  reject: (error: Error) => void;
} {
  let resolve: (value: T) => void = () => undefined;
  let reject: (error: Error) => void = () => undefined;
  const promise = new Promise<T>((settle, fail) => {
    resolve = settle;
    reject = fail;
  });
  return { promise, resolve, reject };
}

describe('useMemberProfileContainer: save requires a successful read', () => {
  it('refuses a save after a failed profile read and never PATCHes', async () => {
    const client = clientOf((_path, options) =>
      options?.method === 'GET'
        ? Promise.reject(new Error('offline'))
        : Promise.resolve(UPDATED),
    );
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true, client }));
    await waitFor(() => expect(result.current.loading).toBe(false));
    await act(async () => {
      result.current.onSave();
    });
    expect(patchCalls(client)).toHaveLength(0);
    expect(result.current.feedback).toEqual({
      tone: 'error',
      message: PROFILE_NOT_LOADED_MESSAGE,
    });
    expect(result.current.saving).toBe(false);
  });
});

describe('useMemberProfileContainer: save while the read is pending', () => {
  it('refuses a save while the profile read is still pending', async () => {
    const pending = deferred<MemberProfile>();
    const client = clientOf((_path, options) =>
      options?.method === 'GET' ? pending.promise : Promise.resolve(UPDATED),
    );
    const { result } = renderHook(() => useMemberProfileContainer({ enabled: true, client }));
    await waitFor(() => expect(result.current.loading).toBe(true));
    await act(async () => {
      result.current.onSave();
    });
    expect(patchCalls(client)).toHaveLength(0);
    expect(result.current.feedback?.message).toBe(PROFILE_NOT_LOADED_MESSAGE);
    await act(async () => {
      pending.resolve(PROFILE);
      await pending.promise;
    });
  });
});

describe('useMemberProfileContainer: late read after save', () => {
  it('does not overwrite the saved fields when a stale read resolves late', async () => {
    const late = deferred<MemberProfile>();
    const first = clientOf((_path, options) =>
      options?.method === 'PATCH' ? Promise.resolve(UPDATED) : Promise.resolve(PROFILE),
    );
    const second = clientOf((_path, options) =>
      options?.method === 'PATCH' ? Promise.resolve(UPDATED) : late.promise,
    );
    const { result, rerender } = renderHook(
      ({ client }: { client: ProfileRequest }) =>
        useMemberProfileContainer({ enabled: true, client }),
      { initialProps: { client: first } },
    );
    await waitFor(() => expect(result.current.profile).toEqual(PROFILE));
    rerender({ client: second });
    act(() => {
      result.current.onChangeField('phone', UPDATED.phone);
    });
    await act(async () => {
      result.current.onSave();
    });
    expect(result.current.fields.phone).toBe(UPDATED.phone);
    await act(async () => {
      late.resolve(PROFILE);
      await late.promise;
    });
    expect(result.current.fields.phone).toBe(UPDATED.phone);
  });
});
