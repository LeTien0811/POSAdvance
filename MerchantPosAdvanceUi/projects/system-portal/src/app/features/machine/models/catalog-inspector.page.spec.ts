import { describe, expect, it } from 'vitest';
import { displayDetailValue } from './catalog-inspector.page';

describe('System AI detail display', () => {
  it('preserves real zero and does not confuse a missing indicator with zero', () => {
    expect(displayDetailValue({ scorecard: { quality: { accuracy: 0 } } }, 'scorecard.quality.accuracy')).toBe('0');
    expect(displayDetailValue({ scorecard: { quality: { accuracy: null } } }, 'scorecard.quality.accuracy')).toBe('Chưa có dữ liệu');
  });

  it('displays only supported leaf values', () => {
    expect(displayDetailValue({ licenseAccepted: false }, 'licenseAccepted')).toBe('Không');
    expect(displayDetailValue({ scorecard: { raw: 'hidden' } }, 'scorecard')).toBe('Chưa có dữ liệu');
  });
});
