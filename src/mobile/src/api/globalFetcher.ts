// Platform `fetch` adapter for the mobile API client (extracted from
// client.ts, 028-platform-stabilization T009, to keep the file inside the
// 200-line logic ceiling). One shared src/mobile/ codebase serves iOS and
// Android. Strict TS: no `any`.

/** Request init accepted by the injectable fetcher (no network in tests). */
export interface ApiRequestInit {
  method?: string;
  headers?: Record<string, string>;
  /** JSON payloads send a string; the P3 photo upload sends multipart `FormData`. */
  body?: string | FormData;
}

/** Minimal response shape produced by the injectable fetcher. */
export interface ApiFetcherResponse {
  status: number;
  /** Raw response headers (names preserved as sent); used for `Retry-After`. */
  headers?: Record<string, string>;
  body: unknown;
}

/** Injectable transport; `(url, init) => response`. */
export type ApiFetcher = (url: string, init?: ApiRequestInit) => Promise<ApiFetcherResponse>;

interface GlobalFetchResponse {
  readonly status: number;
  readonly headers?: unknown;
  json(): Promise<unknown>;
}

type GlobalFetchFn = (
  input: string,
  init?: { method?: string; headers?: Record<string, string>; body?: string | FormData },
) => Promise<GlobalFetchResponse>;

function headersOf(value: unknown): Record<string, string> | undefined {
  if (typeof value !== 'object' || value === null) return undefined;
  const out: Record<string, string> = {};
  const candidate = value as { forEach?: unknown } & Record<string, unknown>;
  if (typeof candidate.forEach === 'function') {
    (candidate.forEach as (callback: (itemValue: unknown, key: unknown) => void) => void)(
      (itemValue, key) => {
        if (typeof key === 'string' && typeof itemValue === 'string') {
          out[key] = itemValue;
        }
      },
    );
    return out;
  }
  for (const [key, itemValue] of Object.entries(candidate)) {
    if (typeof itemValue === 'string') {
      out[key] = itemValue;
    }
  }
  return out;
}

/**
 * Default transport adapting the platform `fetch` to the `ApiFetcher` shape
 * (T106): resolves `{ status, headers, body }` with the body JSON-parsed
 * (unparseable bodies become `{}`), and rejects with `Network unavailable`
 * when no `fetch` transport exists. Lets rotation-gated screens
 * (`OnboardingScreen`, `PhotoUpload`) route P1-P4/P3 through `ApiClient`
 * without each screen reimplementing auth headers or the 401 intercept.
 */
export function createGlobalFetcher(): ApiFetcher {
  return async (url: string, init?: ApiRequestInit): Promise<ApiFetcherResponse> => {
    const slot = globalThis as unknown as { fetch?: GlobalFetchFn };
    if (typeof slot.fetch !== 'function') {
      return Promise.reject(new Error('Network unavailable.'));
    }
    const response = await slot.fetch(url, {
      method: init?.method,
      headers: init?.headers,
      body: init?.body,
    });
    let body: unknown = {};
    try {
      body = await response.json();
    } catch {
      body = {};
    }
    return { status: response.status, headers: headersOf(response.headers), body };
  };
}
