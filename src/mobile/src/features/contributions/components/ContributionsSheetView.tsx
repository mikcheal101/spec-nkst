// Presentational contributions sheet shell: the navy amount header plus the
// fund-picker and checkout subviews. State lives in ContributionsScreen.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { Keyboard, Pressable, Text, View } from 'react-native';

import type { ContributionCategory } from '../api/contributionSubmitApi';
import type {
  ContributionChannel,
  ContributionCurrency,
  UseContributionSubmitResult,
} from '../hooks/useContributionSubmit';
import { ContributionsCheckout } from './ContributionsCheckout';
import { ContributionsFundPicker } from './ContributionsFundPicker';
import { styles } from './ContributionsSheet.styles';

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

export function ContributionsSheetView(props: ContributionsSheetViewProps) {
  const onHeaderPress = useHeaderTap();
  return (
    <View testID="restricted-content" style={styles.wrapper}>
      <View testID="contributions-sheet" style={styles.sheet}>
        <SheetHeader
          amountMinor={props.amountMinor}
          currency={props.currency}
          onPress={onHeaderPress}
        />
        <FundPickerSection {...props} />
        <CheckoutSection {...props} />
      </View>
    </View>
  );
}

function FundPickerSection({
  categories,
  categoriesError,
  categoriesLoading,
  categoryId,
  channel,
  currency,
  onCategorySelect,
  onChannelSelect,
  onCurrencySelect,
  onRetryCategories,
}: ContributionsSheetViewProps) {
  return (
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
  );
}

function CheckoutSection({
  amountMajor,
  channel,
  currency,
  onAmountChange,
  onGiveNow,
  submission,
}: ContributionsSheetViewProps) {
  return (
    <ContributionsCheckout
      amountMajor={amountMajor}
      channel={channel}
      currency={currency}
      formatAmount={formatMinor}
      onAmountChange={onAmountChange}
      onGiveNow={onGiveNow}
      submission={submission}
    />
  );
}

/**
 * E2E-only testability seam: the Detox giving spec must dismiss the numeric
 * keypad (no return key exists) to reach Give Now. Gated behind __DEV__ as
 * well as the env flag, so a production build never enables it even if the
 * variable leaks into the bundle; unset fails closed (non-interactive).
 */
function useHeaderTap(): (() => void) | undefined {
  const devSlot = globalThis as unknown as { __DEV__?: unknown };
  if (devSlot.__DEV__ !== true) return undefined;
  return process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS === 'verified' ? Keyboard.dismiss : undefined;
}

function SheetHeader({
  amountMinor,
  currency,
  onPress,
}: {
  amountMinor: number | null;
  currency: string;
  onPress?: () => void;
}) {
  return (
    <Pressable testID="contributions-amount-header" style={styles.amountHeader} onPress={onPress}>
      <Text style={styles.sheetTitle} accessibilityRole="header">
        {SHEET_TITLE}
      </Text>
      <Text testID="contributions-amount" style={styles.amount}>
        {formatMinor(amountMinor ?? 0, currency)}
      </Text>
      <Text style={styles.gateCopy}>{GATE_COPY}</Text>
    </Pressable>
  );
}
