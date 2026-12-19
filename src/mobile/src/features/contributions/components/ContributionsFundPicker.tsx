// Fund picker for the contributions sheet: fetched category pills, the
// loading/error/empty states, currency and channel toggles, and the
// display-only One-Time/Recurring control. Presentational only.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

import { Pressable, Text, View } from 'react-native';

import type { ContributionCategory } from '../api/contributionSubmitApi';
import type { ContributionChannel, ContributionCurrency } from '../hooks/useContributionSubmit';
import { FrequencyControl } from './ContributionsFrequency';
import { styles } from './ContributionsSheet.styles';

const RETRY_COPY = 'Retry';
const LOADING_CATEGORIES_COPY = 'Loading funds…';
const EMPTY_CATEGORIES_COPY = 'No funds available right now.';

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
      <CategoriesSection
        categories={categories}
        error={categoriesError}
        loading={categoriesLoading}
        onRetry={onRetryCategories}
      />
      <FundPills categories={categories} selectedId={categoryId} onSelect={onCategorySelect} />
      <CurrencyPills selected={currency} onSelect={onCurrencySelect} />
      <ChannelPills selected={channel} onSelect={onChannelSelect} />
      <FrequencyControl />
    </>
  );
}

interface CategoriesSectionProps {
  categories: readonly ContributionCategory[];
  error: string | null;
  loading: boolean;
  onRetry: () => void;
}

function CategoriesSection({ categories, error, loading, onRetry }: CategoriesSectionProps) {
  return (
    <>
      {loading ? (
        <Text testID="contributions-categories-loading" style={styles.categoriesMessage}>
          {LOADING_CATEGORIES_COPY}
        </Text>
      ) : null}
      {error !== null ? <CategoriesErrorNotice error={error} onRetry={onRetry} /> : null}
      {!loading && error === null && categories.length === 0 ? (
        <Text testID="contributions-categories-empty" style={styles.categoriesMessage}>
          {EMPTY_CATEGORIES_COPY}
        </Text>
      ) : null}
    </>
  );
}

function CategoriesErrorNotice({ error, onRetry }: { error: string; onRetry: () => void }) {
  return (
    <View>
      <Text
        testID="contributions-categories-error"
        style={styles.categoriesError}
        accessibilityRole="alert"
        accessibilityLiveRegion="polite"
      >
        {error}
      </Text>
      <Pressable
        testID="contributions-categories-retry"
        style={styles.fundPill}
        onPress={onRetry}
        accessibilityRole="button"
        accessibilityLabel={RETRY_COPY}
      >
        <Text style={styles.fundPillText}>{RETRY_COPY}</Text>
      </Pressable>
    </View>
  );
}

function FundPills({
  categories,
  selectedId,
  onSelect,
}: {
  categories: readonly ContributionCategory[];
  selectedId: string | null;
  onSelect: (id: string) => void;
}) {
  return (
    <View style={styles.fundRow}>
      {categories.map((category) => (
        <Pressable
          key={category.id}
          testID={`contributions-fund-${category.id}`}
          style={styles.fundPill}
          onPress={() => onSelect(category.id)}
          accessibilityRole="button"
          accessibilityLabel={category.name}
          accessibilityState={{ selected: selectedId === category.id }}
        >
          <Text style={styles.fundPillText}>{category.name}</Text>
        </Pressable>
      ))}
    </View>
  );
}

function CurrencyPills({
  selected,
  onSelect,
}: {
  selected: ContributionCurrency;
  onSelect: (currency: ContributionCurrency) => void;
}) {
  return (
    <View style={styles.fundRow}>
      {CURRENCIES.map((code) => (
        <Pressable
          key={code}
          testID={`contributions-currency-${code}`}
          style={styles.fundPill}
          onPress={() => onSelect(code)}
          accessibilityRole="button"
          accessibilityLabel={code}
          accessibilityState={{ selected: selected === code }}
        >
          <Text style={styles.fundPillText}>{code}</Text>
        </Pressable>
      ))}
    </View>
  );
}

function ChannelPills({
  selected,
  onSelect,
}: {
  selected: ContributionChannel;
  onSelect: (channel: ContributionChannel) => void;
}) {
  return (
    <View testID="contributions-channel" style={styles.fundRow}>
      {CHANNELS.map((option) => (
        <Pressable
          key={option.testID}
          testID={option.testID}
          style={styles.fundPill}
          onPress={() => onSelect(option.channel)}
          accessibilityRole="button"
          accessibilityLabel={option.label}
          accessibilityState={{ selected: selected === option.channel }}
        >
          <Text style={styles.fundPillText}>{option.label}</Text>
        </Pressable>
      ))}
    </View>
  );
}
