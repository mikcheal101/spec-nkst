// Contributions tab composition (T068). The tab is hidden for Guest,
// suspended, revoked, unknown-tier, and onboarding-ineligible accounts; the
// backend repeats the 403 check on every call, so this view is never the only
// gate. Give and History share one receipt surface.
// Strict TS: no `any`.

import { useState } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';

import { canOpenContributions, type TierPrincipal } from '../../security/tierGuard';
import { spacing } from '../../theme/tokens';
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

function ContributionsContent({ client }: { client: ContributionTransport }) {
  const [tab, setTab] = useState<ContributionTab>('give');
  const categories = useContributionCategories(client);
  const form = useContributionForm(client);
  const history = useContributionHistory(client);
  const receipt = useContributionReceipt(client);
  const receiptVisible = receipt.loading || receipt.error !== null || receipt.receipt !== null;
  return (
    <View testID="contributions-screen" style={styles.screen}>
      <ContributionTabBar tab={tab} onTab={setTab} />
      <ScrollView testID="contributions-scroll" contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
        {receiptVisible && (
          <ReceiptDetail
            receipt={receipt.receipt}
            loading={receipt.loading}
            error={receipt.error}
            onClose={receipt.close}
          />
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
  );
}

const styles = StyleSheet.create({
  screen: {
    flex: 1,
    padding: spacing.screen,
  },
  content: {
    gap: spacing.group,
    paddingBottom: spacing.screen,
  },
});
