// Category discovery (T064): the member picks one active giving category.
// Purely presentational: loading, error with retry, empty, and the radio rows
// come from props. Each row keeps a 44x44 touch target and exposes its
// selected state; the server re-checks eligibility on every call.
// Strict TS: no `any`.

import type { ReactElement } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { StatusState } from '../../../components/ui';
import { colors, radius, spacing, typography } from '../../../theme/tokens';
import type { ContributionCategory } from '../api/contributionTypes';

/** Minimum touch target from the shared primitive contract. */
const MIN_TARGET = 44;

export interface CategoryListProps {
  readonly categories: readonly ContributionCategory[];
  readonly selectedId: string | null;
  readonly onSelect: (id: string) => void;
  readonly loading?: boolean;
  readonly error?: string | null;
  readonly onRetry?: () => void;
  readonly testID?: string;
}

interface SurfaceInput {
  readonly loading: boolean;
  readonly error: string | null;
  readonly empty: boolean;
  readonly onRetry: (() => void) | undefined;
  readonly testID: string;
}

/** One state surface, or null when rows should render instead. */
function categorySurfaceOf({ loading, error, empty, onRetry, testID }: SurfaceInput): ReactElement | null {
  if (loading) {
    return <StatusState state="loading" title="Loading categories" testID={`${testID}-loading`} />;
  }
  if (error !== null) {
    return (
      <StatusState
        state="error"
        title="Categories unavailable"
        message={error}
        actionLabel={onRetry === undefined ? undefined : 'Retry'}
        onAction={onRetry}
        testID={`${testID}-error`}
      />
    );
  }
  if (empty) {
    return (
      <StatusState
        state="empty"
        title="No categories yet"
        message="Giving categories appear here when the church adds them."
        testID={`${testID}-empty`}
      />
    );
  }
  return null;
}

function CategoryRow({
  category,
  selected,
  onSelect,
  testID,
}: {
  readonly category: ContributionCategory;
  readonly selected: boolean;
  readonly onSelect: (id: string) => void;
  readonly testID: string;
}): ReactElement {
  return (
    <Pressable
      testID={`${testID}-item-${category.id}`}
      onPress={() => onSelect(category.id)}
      accessibilityRole="radio"
      accessibilityLabel={category.name}
      accessibilityState={{ selected }}
      style={[styles.row, selected && styles.rowSelected]}
    >
      <Text style={[styles.name, selected && styles.nameSelected]}>{category.name}</Text>
      <Text style={styles.type}>{category.type}</Text>
    </Pressable>
  );
}

/** Active categories as a radio group, with explicit state surfaces. */
export function CategoryList({
  categories,
  selectedId,
  onSelect,
  loading = false,
  error = null,
  onRetry,
  testID = 'category-list',
}: CategoryListProps): ReactElement {
  const surface = categorySurfaceOf({
    loading,
    error,
    empty: categories.length === 0,
    onRetry,
    testID,
  });
  if (surface !== null) return surface;
  return (
    <View testID={testID} accessibilityLabel="Giving categories">
      {categories.map((category) => (
        <CategoryRow
          key={category.id}
          category={category}
          selected={category.id === selectedId}
          onSelect={onSelect}
          testID={testID}
        />
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  row: {
    minHeight: MIN_TARGET,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: radius.control,
    backgroundColor: colors.surface,
    paddingHorizontal: spacing.control,
    marginBottom: spacing.control,
  },
  rowSelected: {
    borderColor: colors.accent,
    backgroundColor: colors.infoBg,
  },
  name: {
    flexShrink: 1,
    fontSize: typography.body,
    color: colors.text,
  },
  nameSelected: {
    color: colors.info,
    fontWeight: 'bold',
  },
  type: {
    marginLeft: spacing.control,
    fontSize: typography.caption,
    color: colors.textSecondary,
  },
});
