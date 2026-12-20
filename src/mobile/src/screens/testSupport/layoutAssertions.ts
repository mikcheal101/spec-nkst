// Shared narrow-viewport assertions for the screen test suites
// (028-platform-stabilization T009: extracted so test files stay under 300
// lines). Not a test file: no describe/it lives here.

import { screen } from '@testing-library/react-native';

import { MIN_TOUCH_TARGET, REFERENCE_VIEWPORT_WIDTH } from '../../components/ui/ui.constants';

const NARROW_VIEWPORT_WIDTH = REFERENCE_VIEWPORT_WIDTH;

function mergedStyle(element: unknown): Record<string, unknown> {
  const props = (element as { props: Record<string, unknown> }).props;
  const merged: Record<string, unknown> = {};
  const raw = props.style;
  const entries: unknown[] = Array.isArray(raw) ? raw : [raw];
  for (const entry of entries) {
    if (typeof entry === 'object' && entry !== null) {
      Object.assign(merged, entry);
    }
  }
  return merged;
}

function numericStyle(style: Record<string, unknown>, key: string): number | null {
  const value = style[key];
  return typeof value === 'number' ? value : null;
}

/** Asserts no horizontal scroll and a capped content width on a screen pair. */
export function expectFitsViewport(scrollTestID: string, contentTestID: string): void {
  const scrollView = screen.getByTestId(scrollTestID);
  expect(scrollView.props.horizontal === true).toBe(false);
  const content = screen.getByTestId(contentTestID);
  expect(content).toBeDefined();
  const maxWidth = numericStyle(mergedStyle(content), 'maxWidth');
  expect(maxWidth === null || maxWidth <= NARROW_VIEWPORT_WIDTH).toBe(true);
}

/** Asserts the control meets the 44 px minimum touch target. */
export function expectAccessibleTouchTarget(testID: string): void {
  const target = screen.getByTestId(testID);
  const minHeight = numericStyle(mergedStyle(target), 'minHeight');
  expect(minHeight !== null && minHeight >= MIN_TOUCH_TARGET).toBe(true);
}
