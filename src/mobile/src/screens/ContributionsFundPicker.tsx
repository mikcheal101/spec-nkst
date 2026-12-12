// Fund picker for the contributions sheet: fetched category pills, the
// loading/error/empty states, currency and channel toggles, and the
// display-only One-Time/Recurring control. Presentational only.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { Pressable, Text, View } from 'react-native';

import type { ContributionCategory } from '../hooks/contributionSubmitApi';
import type { ContributionChannel, ContributionCurrency } from '../hooks/useContributionSubmit';
import { styles } from './ContributionsScreen.styles';

const RETRY_COPY = 'Retry';
const LOADING_CATEGORIES_COPY = 'Loading funds…';
const EMPTY_CATEGORIES_COPY = 'No funds available right now.';
const FREQUENCY_ONE_TIME = 'One-Time';
const FREQUENCY_RECURRING = 'Recurring';

const CURRENCIES: readonly ContributionCurrency[] = ['NGN', 'USD'];

const CHANNELS: readonly { testID: string; label: string; channel: ContributionChannel }[] = [
  { testID: 'contributions-channel-checkout', label: 'Checkout', channel: 'checkout' },
  { testID: 'contributions-channel-bank-transfer', label: 'Bank Transfer', channel: 'bank-transfer' },
];

export interface ContributionsFundPickerProps {
  readonly categories: readonly ContributionCategory[];
  readonly categoriesError: string | null;
  readonly categoriesLoading: boolean;
  readonly categoryId: string | null;
  readonly channel: ContributionChannel;
  readonly currency: ContributionCurrency;
  readonly onCategorySelect: (id: string) => void;
  readonly onChannelSelect: (channel: ContributionChannel) => void;
  readonly onCurrencySelect: (currency: ContributionCurrency) => void;
  readonly onRetryCategories: () => void;
}

export function ContributionsFundPicker({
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
}: ContributionsFundPickerProps) {
  return (
    <>
      {categoriesLoading ? (
        <Text testID="contributions-categories-loading" style={styles.categoriesMessage}>
          {LOADING_CATEGORIES_COPY}
        </Text>
      ) : null}
      {categoriesError !== null ? (
        <View>
          <Text
            testID="contributions-categories-error"
            style={styles.categoriesError}
            accessibilityRole="alert"
            accessibilityLiveRegion="polite"
          >
            {categoriesError}
          </Text>
          <Pressable
            testID="contributions-categories-retry"
            style={styles.fundPill}
            onPress={onRetryCategories}
            accessibilityRole="button"
            accessibilityLabel={RETRY_COPY}
          >
            <Text style={styles.fundPillText}>{RETRY_COPY}</Text>
          </Pressable>
        </View>
      ) : null}
      {!categoriesLoading && categoriesError === null && categories.length === 0 ? (
        <Text testID="contributions-categories-empty" style={styles.categoriesMessage}>
          {EMPTY_CATEGORIES_COPY}
        </Text>
      ) : null}
      <View style={styles.fundRow}>
        {categories.map((category) => (
          <Pressable
            key={category.id}
            testID={`contributions-fund-${category.id}`}
            style={styles.fundPill}
            onPress={() => onCategorySelect(category.id)}
            accessibilityRole="button"
            accessibilityLabel={category.name}
            accessibilityState={{ selected: categoryId === category.id }}
          >
            <Text style={styles.fundPillText}>{category.name}</Text>
          </Pressable>
        ))}
      </View>
      <View style={styles.fundRow}>
        {CURRENCIES.map((code) => (
          <Pressable
            key={code}
            testID={`contributions-currency-${code}`}
            style={styles.fundPill}
            onPress={() => onCurrencySelect(code)}
            accessibilityRole="button"
            accessibilityLabel={code}
            accessibilityState={{ selected: currency === code }}
          >
            <Text style={styles.fundPillText}>{code}</Text>
          </Pressable>
        ))}
      </View>
      <View testID="contributions-channel" style={styles.fundRow}>
        {CHANNELS.map((option) => (
          <Pressable
            key={option.testID}
            testID={option.testID}
            style={styles.fundPill}
            onPress={() => onChannelSelect(option.channel)}
            accessibilityRole="button"
            accessibilityLabel={option.label}
            accessibilityState={{ selected: channel === option.channel }}
          >
            <Text style={styles.fundPillText}>{option.label}</Text>
          </Pressable>
        ))}
      </View>
      <View testID="contributions-frequency" style={styles.segmented}>
        <View testID="contributions-frequency-one-time" style={styles.segmentSelected}>
          <Text style={styles.segmentSelectedText}>{FREQUENCY_ONE_TIME}</Text>
        </View>
        <View testID="contributions-frequency-recurring" style={styles.segment}>
          <Text style={styles.segmentText}>{FREQUENCY_RECURRING}</Text>
        </View>
      </View>
    </>
  );
}
