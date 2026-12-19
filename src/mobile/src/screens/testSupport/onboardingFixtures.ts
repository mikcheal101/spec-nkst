// Shared fixtures and the fetch stub for the OnboardingScreen suites
// (028-platform-stabilization T009: extracted so each test file stays under
// 300 lines). Not a test file: no describe/it lives here.

import type { ApiErrorEnvelope } from '../../api/types';

export interface QueuedApiReply {
  status: number;
  body: unknown;
}

interface StubJsonResponse {
  ok: boolean;
  status: number;
  json: () => Promise<unknown>;
}

const fetchSlot = globalThis as unknown as { fetch?: unknown };

let replyQueue: QueuedApiReply[];
let requestedUrls: string[];
let holdFirstReply: boolean;

function fetchStub(input: unknown): Promise<unknown> {
  requestedUrls.push(typeof input === 'string' ? input : JSON.stringify(input));
  if (holdFirstReply && requestedUrls.length === 1) {
    return new Promise<unknown>(() => undefined);
  }
  const next: QueuedApiReply = replyQueue.shift() ?? { status: 200, body: {} };
  const payload: StubJsonResponse = {
    ok: next.status >= 200 && next.status < 300,
    status: next.status,
    json: (): Promise<unknown> => Promise.resolve(next.body),
  };
  return Promise.resolve(payload);
}

/** Installs the fetch stub and queues the P1/P2/P3/P4 replies in call order. */
export function queueReplies(replies: QueuedApiReply[]): void {
  replyQueue = [...replies];
  requestedUrls = [];
  holdFirstReply = false;
  fetchSlot.fetch = fetchStub;
}

export function dropFetchStub(): void {
  delete fetchSlot.fetch;
}

/** Number of requests the screen has made since the last queueReplies. */
export function requestedCount(): number {
  return requestedUrls.length;
}

/** Holds the first reply forever so the loading state stays visible. */
export function holdFirstQueuedReply(): void {
  holdFirstReply = true;
}

export const REQUIRED_FIELD_LABELS: readonly string[] = [
  'Display name',
  'Phone',
  'Email',
  'Street',
  'City',
  'State or region',
  'Country',
];

export function emptyDraftBody(): QueuedApiReply {
  return {
    status: 200,
    body: {
      draft: null,
      completionState: 'incomplete',
      missingFields: [
        'displayName',
        'phone',
        'email',
        'street',
        'city',
        'stateOrRegion',
        'country',
        'baptismStatus',
        'communicantStatus',
        'photoId',
      ],
    },
  };
}

export function addressOnlyDraftBody(): QueuedApiReply {
  return {
    status: 200,
    body: {
      draft: {
        displayName: '',
        phone: '',
        email: '',
        street: '12 Adeola Odeku Street',
        city: 'Lagos',
        stateOrRegion: 'Lagos State',
        country: 'Nigeria',
        postalCode: '',
        baptismStatus: 'not_baptized',
        communicantStatus: 'not_communicant',
        photoId: null,
        photoPreviewUrl: null,
      },
      completionState: 'incomplete',
      missingFields: ['displayName', 'phone', 'email', 'photoId'],
    },
  };
}

export function completeDraftBody(): QueuedApiReply {
  return {
    status: 200,
    body: {
      draft: {
        displayName: 'Adaeze Okafor',
        phone: '+2348012345678',
        email: 'adaeze.okafor@example.com',
        street: '12 Adeola Odeku Street',
        city: 'Lagos',
        stateOrRegion: 'Lagos State',
        country: 'Nigeria',
        postalCode: '100001',
        baptismStatus: 'baptized',
        baptismDate: '2019-04-14',
        baptismPlace: 'Lagos Island Church',
        communicantStatus: 'communicant',
        communicantDate: '2021-06-20',
        communicantPlace: 'Lagos Island Church',
        photoId: 'photo-019-valid',
        photoPreviewUrl: 'https://media.test/church-a/photo-019-valid',
      },
      completionState: 'complete',
      missingFields: [],
    },
  };
}

export function photoUploadSuccessBody(): QueuedApiReply {
  return {
    status: 201,
    body: {
      photoId: 'photo-019-valid',
      size: 240000,
      mediaType: 'JPG',
      previewUrl: 'https://media.test/church-a/photo-019-valid',
    },
  };
}

export function submitSuccessBody(): QueuedApiReply {
  return {
    status: 200,
    body: {
      verificationStatus: 'pending_verification',
      profileId: 'profile-019-1',
      submittedAt: '2026-12-07T10:00:00.000Z',
    },
  };
}

export function errorEnvelopeBody(envelope: ApiErrorEnvelope): QueuedApiReply {
  return { status: envelope.status, body: envelope };
}

export function lockedEnvelope(): ApiErrorEnvelope {
  return {
    status: 403,
    error: 'STATUS_LOCKED',
    message: 'Profile is pending_verification and rejects edits.',
    requestId: 'req-t039-locked',
  };
}

export function phoneConflictEnvelope(): ApiErrorEnvelope {
  return {
    status: 409,
    error: 'PHONE_CONFLICT',
    message: 'Phone already exists.',
    requestId: 'req-t039-phone-conflict',
    conflictingField: 'phone',
  };
}

export function emailConflictEnvelope(): ApiErrorEnvelope {
  return {
    status: 409,
    error: 'EMAIL_CONFLICT',
    message: 'Email already exists.',
    requestId: 'req-t039-email-conflict',
    conflictingField: 'email',
  };
}

export function rateLimitedEnvelope(): ApiErrorEnvelope {
  return {
    status: 429,
    error: 'RATE_LIMITED',
    message: 'Too many requests. Retry after 30 seconds.',
    requestId: 'req-t039-rate-limited',
  };
}
