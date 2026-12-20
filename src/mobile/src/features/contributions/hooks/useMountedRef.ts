// Mounted flag for async hooks: a response that lands after unmount must not
// write state. One ref per mount; the cleanup flips it once.
// Strict TS: no `any`.

import { useEffect, useRef, type RefObject } from 'react';

export function useMountedRef(): RefObject<boolean> {
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);
  return mounted;
}
