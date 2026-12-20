// Member announcements tab content (028-platform-stabilization T112): the
// live scoped feed over the shell-owned gated client. Scope stays
// server-side; this tab renders what the scoped read returns.
// The announcements feature is imported through its barrel only.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { AnnouncementsView, useAnnouncementsFeed } from '../features/announcements';
import type { ApiClient } from '../api/client';

export interface MemberAnnouncementsTabProps {
  /** Shell-owned gated client; every read carries the bearer session. */
  readonly client: Pick<ApiClient, 'request'>;
}

/** Loads the scoped feed and renders the four read states. */
export function MemberAnnouncementsTab({ client }: MemberAnnouncementsTabProps) {
  const feed = useAnnouncementsFeed(client);
  return (
    <AnnouncementsView
      announcements={feed.announcements}
      isLoading={feed.isLoading}
      error={feed.error}
      onRetry={feed.retry}
    />
  );
}
