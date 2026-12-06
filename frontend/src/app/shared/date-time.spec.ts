import { formatDateTime } from './date-time';

describe('date-time', () => {
  it('scn_rf07_11_dateIsBrazilianFormat', () => {
    expect(formatDateTime('2026-12-05T13:00:00Z')).toMatch(/^\d{2}\/\d{2}\/2026 \d{2}:\d{2}$/);
    expect(formatDateTime('2026-01-02T12:00:00Z')).toMatch(/^0[12]\/01\/2026 /);
  });
});
