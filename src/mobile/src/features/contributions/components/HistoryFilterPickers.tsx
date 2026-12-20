// Category, status, and currency filter pills for the history list. Each pill
// set maps a nullable filter to an explicit "All" choice and back.
// Strict TS: no `any`.

import type { ReactElement } from 'react';

import type {
  HistoryCurrencyFilter,
  HistoryFilterAction,
  HistoryFilters,
  HistoryStatusFilter,
} from '../validation/historyFilters';
import { OptionPicker, type PickerOption } from './OptionPicker';

const ALL = 'ALL';

/** Minimal category shape the filter needs; the full row is assignable. */
export interface CategoryOption {
  readonly id: string;
  readonly name: string;
}

const STATUS_OPTIONS: readonly PickerOption<string>[] = [
  { value: ALL, label: 'All' },
  { value: 'PENDING', label: 'Pending' },
  { value: 'SETTLED', label: 'Settled' },
  { value: 'FAILED', label: 'Failed' },
];

const CURRENCY_OPTIONS: readonly PickerOption<string>[] = [
  { value: ALL, label: 'All' },
  { value: 'NGN', label: 'NGN' },
  { value: 'USD', label: 'USD' },
  { value: 'GBP', label: 'GBP' },
];

interface FilterPickerProps<T extends string> {
  readonly label: string;
  readonly options: readonly PickerOption<string>[];
  readonly value: T | null;
  readonly onSelect: (value: T | null) => void;
  readonly testID: string;
}

/** Nullable filter mapped to the "All" pill and back. */
function FilterPicker<T extends string>({
  label,
  options,
  value,
  onSelect,
  testID,
}: FilterPickerProps<T>): ReactElement {
  return (
    <OptionPicker
      label={label}
      options={options}
      selected={value ?? ALL}
      onSelect={(next) => onSelect(next === ALL ? null : (next as T))}
      testID={testID}
    />
  );
}

export interface HistoryFilterPickersProps {
  readonly filters: HistoryFilters;
  readonly categories: readonly CategoryOption[];
  readonly onFilter: (action: HistoryFilterAction) => void;
  readonly testID: string;
}

/** The three pill dimensions of the history filter bar. */
export function HistoryFilterPickers({
  filters,
  categories,
  onFilter,
  testID,
}: HistoryFilterPickersProps): ReactElement {
  return (
    <>
      <FilterPicker
        label="Category"
        options={[
          { value: ALL, label: 'All' },
          ...categories.map((category) => ({ value: category.id, label: category.name })),
        ]}
        value={filters.categoryId}
        onSelect={(value) => onFilter({ type: 'category', value })}
        testID={`${testID}-category`}
      />
      <FilterPicker
        label="Status"
        options={STATUS_OPTIONS}
        value={filters.status}
        onSelect={(value: HistoryStatusFilter | null) => onFilter({ type: 'status', value })}
        testID={`${testID}-status`}
      />
      <FilterPicker
        label="Currency"
        options={CURRENCY_OPTIONS}
        value={filters.currency}
        onSelect={(value: HistoryCurrencyFilter | null) => onFilter({ type: 'currency', value })}
        testID={`${testID}-currency`}
      />
    </>
  );
}
