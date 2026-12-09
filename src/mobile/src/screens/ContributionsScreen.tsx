// Contributions sheet skeleton (Group B shell + 005): navy amount header +
// fund pills + One-Time/Recurring segmented control + Give Now. Inert and
// hardcoded: no amounts computed, no checkout wired. The outer wrapper keeps
// testID `restricted-content` for the shell verification-gate tests.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { Pressable, Text, View } from 'react-native';

import { TIER_DENIAL_ROUTE } from '../security/tierGuard';
import { useTierGuard, type TierGuardState } from '../hooks/useTierGuard';
import { styles } from './ContributionsScreen.styles';

/** Re-guard input; absent disables redirect without changing the sheet. */
const INERT_GUARD: TierGuardState = {
  principal: null,
  currentRoute: TIER_DENIAL_ROUTE,
  navigate: () => undefined,
};

/** Hardcoded skeleton copy: no checkout is wired in this slice. */
const SHEET_TITLE = 'Contributions';
const GATE_COPY = 'Available to verified members of your church.';
const AMOUNT_COPY = '$0.00';
const FREQUENCY_ONE_TIME = 'One-Time';
const FREQUENCY_RECURRING = 'Recurring';
const GIVE_NOW_COPY = 'Give Now';

const FUND_PILLS: readonly { testID: string; label: string }[] = [
  { testID: 'contributions-fund-tithe', label: 'Tithe' },
  { testID: 'contributions-fund-offering', label: 'Offering' },
  { testID: 'contributions-fund-thanksgiving', label: 'Thanksgiving' },
];

export interface ContributionsScreenProps {
  /** Lifecycle re-guard; restricted screens re-guard on navigation. */
  readonly guard?: TierGuardState;
}

/** Fund pill row: Tithe, Offering, Thanksgiving. */
const FundPillRow = () => (
  <View style={styles.fundRow}>
    {FUND_PILLS.map((pill) => (
      <View key={pill.testID} testID={pill.testID} style={styles.fundPill}>
        <Text style={styles.fundPillText}>{pill.label}</Text>
      </View>
    ))}
  </View>
);

/** One-Time/Recurring segmented control. */
const FrequencySelector = () => (
  <View testID="contributions-frequency" style={styles.segmented}>
    <View testID="contributions-frequency-one-time" style={styles.segmentSelected}>
      <Text style={styles.segmentSelectedText}>{FREQUENCY_ONE_TIME}</Text>
    </View>
    <View testID="contributions-frequency-recurring" style={styles.segment}>
      <Text style={styles.segmentText}>{FREQUENCY_RECURRING}</Text>
    </View>
  </View>
);

/** Give Now action; inert in this slice. */
const GiveNowButton = () => (
  <Pressable
    testID="contributions-give-now"
    style={styles.giveNow}
    onPress={() => undefined}
    accessibilityRole="button"
    accessibilityLabel={GIVE_NOW_COPY}
  >
    <Text style={styles.giveNowText}>{GIVE_NOW_COPY}</Text>
  </Pressable>
);

export function ContributionsScreen({ guard }: ContributionsScreenProps = {}) {
  useTierGuard(guard ?? INERT_GUARD);
  return (
    <View testID="restricted-content" style={styles.wrapper}>
      <View testID="contributions-sheet" style={styles.sheet}>
        <View testID="contributions-amount-header" style={styles.amountHeader}>
          <Text style={styles.sheetTitle} accessibilityRole="header">
            {SHEET_TITLE}
          </Text>
          <Text testID="contributions-amount" style={styles.amount}>
            {AMOUNT_COPY}
          </Text>
          <Text style={styles.gateCopy}>{GATE_COPY}</Text>
        </View>
        <FundPillRow />
        <FrequencySelector />
        <GiveNowButton />
      </View>
    </View>
  );
}
