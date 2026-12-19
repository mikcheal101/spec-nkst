// Announcements feature entry point (028-platform-stabilization T112).
// Navigation and the shell import this file only, never the internals.
// Strict TS: no `any`.

export { AnnouncementsView } from './components/AnnouncementsView';
export { AnnouncementsScreen } from './components/AnnouncementsScreen';
export { NotificationsScreen } from './components/NotificationsScreen';
export { useAnnouncementsFeed } from './hooks/useAnnouncementsFeed';
