// Shell-owned onboarding transport plus gate refs (028-platform-stabilization
// T009: split out of OnboardingScreen.tsx).

import { useRef } from 'react';
import type { OnboardingRequest, OnboardingScreenProps } from '../api/model';

export interface OnboardingTransport {
  clientRef: { current: OnboardingRequest };
  onSessionExpiredRef: { current: (() => void) | undefined };
  onRotationRequiredRef: { current: ((route: string) => void) | undefined };
}

/**
 * Gated transport (T106, T165): the shell-owned client is the single
 * transport - no per-mount default is minted, so the keystore is never
 * hydrated here (the shell owns the session). Refs only (no reactive reads):
 * the transport is stable for the screen.
 */
export function useOnboardingTransport(props: OnboardingScreenProps): OnboardingTransport {
  const clientRef = useRef<OnboardingRequest>(props.client);
  clientRef.current = props.client;
  const onSessionExpiredRef = useRef(props.onSessionExpired);
  onSessionExpiredRef.current = props.onSessionExpired;
  const onRotationRequiredRef = useRef(props.onRotationRequired);
  onRotationRequiredRef.current = props.onRotationRequired;
  return { clientRef, onSessionExpiredRef, onRotationRequiredRef };
}
