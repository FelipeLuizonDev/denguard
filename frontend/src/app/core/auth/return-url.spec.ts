import { DEFAULT_AFTER_LOGIN, safeReturnUrl } from './return-url';

describe('safeReturnUrl', () => {
  it('scn_rf02_18_acceptsInternalPaths', () => {
    expect(safeReturnUrl('/panel')).toBe('/panel');
    expect(safeReturnUrl('/panel/reports?page=2')).toBe('/panel/reports?page=2');
  });

  it.each([
    null,
    undefined,
    '',
    'panel',
    '//evil.example',
    '/\\evil.example',
    'https://evil.example/x',
    'javascript:alert(1)',
  ])('scn_rf02_18_rejectsExternalOrInvalidTarget %s', (value) => {
    expect(safeReturnUrl(value)).toBe(DEFAULT_AFTER_LOGIN);
  });

  it('scn_rf02_18_neverReturnsToLogin', () => {
    expect(safeReturnUrl('/login?returnUrl=/panel')).toBe(DEFAULT_AFTER_LOGIN);
  });
});
