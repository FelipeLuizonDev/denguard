import { TestBed } from '@angular/core/testing';
import { SESSION_KEY, Session, SessionStore } from './session-store';

const NOW = Date.parse('2026-12-06T12:00:00Z');
const session: Session = {
  token: 'token-1',
  expiresAt: '2026-12-06T12:30:00Z',
  role: 'AGENT',
  email: 'agente@example.com',
};

describe('SessionStore', () => {
  let store: SessionStore;

  beforeEach(() => {
    sessionStorage.clear();
    store = TestBed.inject(SessionStore);
  });

  it('scn_rf02_9_savesAndLoadsTheSession', () => {
    store.save(session);

    expect(JSON.parse(sessionStorage.getItem(SESSION_KEY) ?? '{}')).toEqual(session);
    expect(store.load(NOW)).toEqual(session);
  });

  it('scn_rf02_16_expiredSessionIsDiscarded', () => {
    store.save(session);

    expect(store.load(Date.parse('2026-12-06T12:30:00Z'))).toBeNull();
    expect(sessionStorage.getItem(SESSION_KEY)).toBeNull();
  });

  it.each([
    'not json',
    '{"token":"x"}',
    '{"token":"x","expiresAt":"bad","role":"AGENT","email":"a"}',
    'null',
  ])('scn_rf02_16_corruptedSessionIsDiscarded %s', (raw) => {
    sessionStorage.setItem(SESSION_KEY, raw);

    expect(store.load(NOW)).toBeNull();
    expect(sessionStorage.getItem(SESSION_KEY)).toBeNull();
  });

  it('scn_rf02_17_clearRemovesTheSession', () => {
    store.save(session);

    store.clear();

    expect(store.load(NOW)).toBeNull();
  });
});
