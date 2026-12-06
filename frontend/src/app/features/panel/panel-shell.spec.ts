import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { REGIONS_URL } from '../../testing/analysis-testing';
import { startPanel, texts } from '../../testing/panel-testing';

describe('PanelShell', () => {
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    document.body.innerHTML = '';
  });

  it('scn_rnf12_3_navigationMarksTheCurrentSection', async () => {
    const test = await startPanel();
    await test.harness.navigateByUrl('/panel/analyses/new');
    test.http.expectOne(REGIONS_URL).flush([]);
    await test.stable();
    const nav = test.root().querySelector('nav[aria-label="Seções do painel"]') as HTMLElement;

    expect(texts(nav, 'a')).toEqual(['Denúncias', 'Mapa', 'Análise de região']);
    expect(Array.from(nav.querySelectorAll('a')).map((a) => a.getAttribute('href'))).toEqual([
      '/panel/reports',
      '/panel/map',
      '/panel/analyses/new',
    ]);
    expect(Array.from(nav.querySelectorAll('a')).map((a) => a.getAttribute('aria-current'))).toEqual([null, null, 'page']);
  });
});
