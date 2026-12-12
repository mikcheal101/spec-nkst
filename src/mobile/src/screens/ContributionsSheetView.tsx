// Presentational contributions sheet shell: the navy amount header plus the
// fund-picker and checkout subviews. State lives in ContributionsScreen.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { Keyboard, Pressable, Text, View } from 'react-native';

import type { ContributionCategory } from '../hooks/contributionSubmitApi';
import type {
  ContributionChannel,
  ContributionCurrency,
  UseContributionSubmitResult,
} from '../hooks/useContributionSubmit';
import { ContributionsCheckout } from './ContributionsCheckout';
import { ContributionsFundPicker } from './ContributionsFundPicker';
import { styles } from './ContributionsScreen.styles';

const SHEET_TITLE = 'Contributions';
const GATE_COPY = 'Available to verified members of your church.';

/** Formats minor units for display (the API never converts currency). */
export function formatMinor(amountMinor: number, currency: string): string {
  return `${currency} ${(amountMinor / 100).toFixed(2)}`;
}

/** Parses a major-unit entry ("12.50") into positive integer minor units. */
export function parseAmountMinor(value: string): number | null {
  const trimmed = value.trim();
  if (trimmed.length === 0) return null;
  const major = Number(trimmed);
  if (!Number.isFinite(major) || major <= 0) return null;
  const minor = Math.round(major * 100);
  return minor > 0 ? minor : null;
}

export interface ContributionsSheetViewProps {
  readonly amountMajor: string;
  readonly amountMinor: number | null;
  readonly categories: readonly ContributionCategory[];
  readonly categoriesError: string | null;
  readonly categoriesLoading: boolean;
  readonly categoryId: string | null;
  readonly channel: ContributionChannel;
  readonly currency: ContributionCurrency;
  readonly onAmountChange: (value: string) => void;
  readonly onCategorySelect: (id: string) => void;
  readonly onChannelSelect: (channel: ContributionChannel) => void;
  readonly onCurrencySelect: (currency: ContributionCurrency) => void;
  readonly onGiveNow?: () => void;
  readonly onRetryCategories: () => void;
  readonly submission: UseContributionSubmitResult;
}

export function ContributionsSheetView({
  amountMajor,
  amountMinor,
  categories,
  categoriesError,
  categoriesLoading,
  categoryId,
  channel,
  currency,
  onAmountChange,
  onCategorySelect,
  onChannelSelect,
  onCurrencySelect,
  onGiveNow,
  onRetryCategories,
  submission,
}: ContributionsSheetViewProps) {
  // E2E-only testability seam: the Detox giving spec must dismiss the numeric
  // keypad (no return key exists) to reach Give Now. Gated behind __DEV__ as
  // well as the env flag, so a production build never enables it even if the
  // variable leaks into the bundle; unset fails closed (non-interactive).
  const devSlot = globalThis as unknown as { __DEV__?: unknown };
  const dismissKeyboardOnHeaderTap =
    devSlot.__DEV__ === true && process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS === 'verified'
      ? Keyboard.dismiss
      : undefined;
  return (
    <View testID="restricted-content" style={styles.wrapper}>
      <View testID="contributions-sheet" style={styles.sheet}>
        <Pressable
          testID="contributions-amount-header"
          style={styles.amountHeader}
          onPress={dismissKeyboardOnHeaderTap}
        >
          <Text style={styles.sheetTitle} accessibilityRole="header">
            {SHEET_TITLE}
          </Text>
          <Text testID="contributions-amount" style={styles.amount}>
            {formatMinor(amountMinor ?? 0, currency)}
          </Text>
          <Text style={styles.gateCopy}>{GATE_COPY}</Text>
        </Pressable>
        <ContributionsFundPicker
          categories={categories}
          categoriesError={categoriesError}
          categoriesLoading={categoriesLoading}
          categoryId={categoryId}
          channel={channel}
          currency={currency}
          onCategorySelect={onCategorySelect}
          onChannelSelect={onChannelSelect}
          onCurrencySelect={onCurrencySelect}
          onRetryCategories={onRetryCategories}
        />
        <ContributionsCheckout
          amountMajor={amountMajor}
          channel={channel}
          currency={currency}
          formatAmount={formatMinor}
          onAmountChange={onAmountChange}
          onGiveNow={onGiveNow}
          submission={submission}
        />
      </View>
    </View>
  );
}
