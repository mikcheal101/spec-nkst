/**
 * T064 CategoryList: loading, error with retry, empty, and the radio rows with
 * selected state and press routing.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import type { ContributionCategory } from '../api/contributionTypes';
import { CategoryList } from '../components/CategoryList';

const CATEGORIES: readonly ContributionCategory[] = [
  { id: '7', name: 'Tithe', type: 'TITHE', active: true },
  { id: '8', name: 'Offering', type: 'OFFERING', active: true },
];

describe('CategoryList surfaces', () => {
  it('shows the loading surface first', () => {
    render(<CategoryList categories={[]} selectedId={null} onSelect={jest.fn()} loading />);
    expect(screen.getByTestId('category-list-loading')).toBeTruthy();
  });

  it('shows the error surface with a retry action', () => {
    const onRetry = jest.fn();
    render(
      <CategoryList categories={[]} selectedId={null} onSelect={jest.fn()} error="No network" onRetry={onRetry} />,
    );
    expect(screen.getByText('No network')).toBeTruthy();
    fireEvent.press(screen.getByTestId('category-list-error-action'));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });

  it('shows the empty surface when the church has no categories', () => {
    render(<CategoryList categories={[]} selectedId={null} onSelect={jest.fn()} />);
    expect(screen.getByTestId('category-list-empty')).toBeTruthy();
  });

  it('omits the retry action without a handler', () => {
    render(<CategoryList categories={[]} selectedId={null} onSelect={jest.fn()} error="No network" />);
    expect(screen.queryByTestId('category-list-error-action')).toBeNull();
  });
});

describe('CategoryList rows', () => {
  it('marks the selected category and routes a press', () => {
    const onSelect = jest.fn();
    render(<CategoryList categories={CATEGORIES} selectedId="8" onSelect={onSelect} />);
    expect(screen.getByTestId('category-list-item-7').props.accessibilityState).toEqual({
      selected: false,
    });
    expect(screen.getByTestId('category-list-item-8').props.accessibilityState).toEqual({
      selected: true,
    });
    fireEvent.press(screen.getByTestId('category-list-item-7'));
    expect(onSelect).toHaveBeenCalledWith('7');
  });
});
