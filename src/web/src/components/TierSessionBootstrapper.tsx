// Tier session bootstrap.
// Mounts the tier session refresh at app root so the member-tier store is
// seeded from authoritative server data as soon as an authenticated session
// exists. Previously the refresh hook only mounted inside TierUpgradeGuidance,
// which renders solely when the tier is already known — so refresh never ran
// at startup and the store stayed unknown. Renders nothing and never gates
// children: an unknown tier still renders, and the backend remains authority.

import { useTierSession } from '../hooks/useTierSession'

export default function TierSessionBootstrapper() {
  // Mounting the hook is the refresh trigger: useTierSession refreshes once
  // per mount, and App remounts this component (via key) whenever the
  // authenticated identity changes.
  // The hook needs the QueryClientProvider that main.tsx always mounts in
  // production. Bare unit-test renders of App omit providers, and a missing
  // client throws during render — confine that failure here so the
  // best-effort bootstrap can never crash the tree.
  try {
    useTierSession()
  } catch {
    // No QueryClientProvider: no cache to seed or purge, nothing to refresh.
  }
  return null
}
