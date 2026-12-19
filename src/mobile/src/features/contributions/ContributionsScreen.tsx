// Contributions tab composition (T068). The tab is hidden for Guest,
// suspended, revoked, unknown-tier, and onboarding-ineligible accounts; the
// backend repeats the 403 check on every call, so this view is never the only
// gate. Give and History share one receipt surface.
// Strict TS: no `any`.

import { useState } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';

import { canOpenContributions, type TierPrincipal } from '../../security/tierGuard';
import { colors, spacing } from '../../theme/tokens';
import type { ContributionTransport } from './api/contributionsApi';
import { ContributionTabBar, type ContributionTab } from './components/ContributionTabBar';
import { GiveTab, HistoryTab } from './components/ContributionTabContent';
import { ReceiptDetail } from './components/ReceiptDetail';
import { useContributionCategories } from './hooks/useContributionCategories';
import { useContributionForm } from './hooks/useContributionForm';
import { useContributionHistory } from './hooks/useContributionHistory';
import { useContributionReceipt } from './hooks/useContributionReceipt';

export interface ContributionsScreenProps {
  /** Shell-owned gated transport; no token ever appears in a URL here. */
  readonly client: ContributionTransport;
  /** Session principal; a missing or Guest principal hides the tab. */
  readonly principal?: TierPrincipal | null;
  /** Standard Member eligibility flag from the privilege matrix. */
  readonly eligibleStandard?: boolean;
}

/**
 * Member Contributions tab. Renders nothing unless the principal may open
 * contributions (Standard Member with eligibility, or Verified Communicant).
 */
export function ContributionsScreen({
  client,
  principal = null,
  eligibleStandard = true,
}: ContributionsScreenProps) {
  const visible = canOpenContributions(
    principal,
    { churchId: principal?.churchId },
    eligibleStandard,
  );
  if (!visible) return null;
  return <ContributionsContent client={client} />;
}

/**
 * Tab switch shared by the bar. History loads once per filter/page, so it is
 * reloaded on open or a contribution filed a moment ago stays invisible.
 */
function tabHandler(
  setTab: (tab: ContributionTab) => void,
  reload: () => Promise<void>,
): (next: ContributionTab) => void {
  return (next) => {
    setTab(next);
    if (next === 'history') void reload();
  };
}

function ContributionsContent({ client }: { client: ContributionTransport }) {
  const [tab, setTab] = useState<ContributionTab>('give');
  const categories = useContributionCategories(client);
  const form = useContributionForm(
    client,
    (categoryId) => categories.categories.find((row) => row.id === categoryId)?.currency ?? null,
  );
  const history = useContributionHistory(client);
  const receipt = useContributionReceipt(client);
  const receiptVisible = receipt.loading || receipt.error !== null || receipt.receipt !== null;
  return (
    <View testID="contributions-screen" style={styles.screen}>
      <View testID="contributions-surface" style={styles.surface}>
        <ContributionTabBar tab={tab} onTab={tabHandler(setTab, history.reload)} />
        <ScrollView testID="contributions-scroll" contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
          {receiptVisible && (
            <ReceiptDetail receipt={receipt.receipt} loading={receipt.loading} error={receipt.error} onClose={receipt.close} />
          )}
          {tab === 'give' ? (
            <GiveTab form={form} categories={categories} />
          ) : (
            <HistoryTab
              history={history}
              categories={categories.categories}
              onOpenReceipt={(id) => {
                void receipt.open(id);
              }}
            />
          )}
        </ScrollView>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  screen: {
    flex: 1,
    // Detox iOS scores visibility on the tested view's own painted region;
    // the background must be on this element, not only on a child.
    backgroundColor: colors.surface,
  },
  // Opaque surface: it fills the whole `contributions-screen` rect (padding
  // lives inside it), so the painted child covers the container completely.
  // Detox iOS scores visibility by painted pixels; a transparent bare
  // container with sparse children stays below the 75% threshold and reads
  // as invisible even though it is mounted on screen.
  surface: {
    flex: 1,
    backgroundColor: colors.surface,
    padding: spacing.screen,
  },
  content: {
    gap: spacing.group,
    paddingBottom: spacing.screen,
  },
});
