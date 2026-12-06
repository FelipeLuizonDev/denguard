import { convertToParamMap } from '@angular/router';
import { readQueueQuery, toQueryParams } from './queue-query';

const read = (params: Record<string, string>) => readQueueQuery(convertToParamMap(params));

describe('queue-query', () => {
  it('scn_rf07_12_readsStatusAndPage', () => {
    expect(read({ status: 'UNDER_REVIEW', page: '2' })).toEqual({ query: { status: 'UNDER_REVIEW', page: 2 }, valid: true });
    expect(read({})).toEqual({ query: { status: null, page: 0 }, valid: true });
  });

  it('scn_rf07_12_invalidValuesFallBackToTheDefault', () => {
    expect(read({ status: 'FOO', page: '1' })).toEqual({ query: { status: null, page: 1 }, valid: false });
    for (const page of ['-1', 'abc', '1.5', '', '1e3']) {
      expect(read({ page }), page).toEqual({ query: { status: null, page: 0 }, valid: false });
    }
  });

  it('scn_rf07_12_writesOnlyWhatIsSet', () => {
    expect(toQueryParams({ status: null, page: 0 })).toEqual({ status: null, page: null });
    expect(toQueryParams({ status: 'RESOLVED', page: 3 })).toEqual({ status: 'RESOLVED', page: 3 });
  });
});
