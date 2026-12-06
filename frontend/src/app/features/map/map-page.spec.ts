import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { NETWORK_MESSAGE, SERVER_MESSAGE } from '../../core/api/api-error';
import { MAP_CONFIG } from '../../core/map/map-config';
import { MapPoint, Region } from '../../core/map/map-models';
import { API, PanelTest, startPanel, text, texts } from '../../testing/panel-testing';

const REGIONS = `${API}/api/public/regions`;
const MAP = `${API}/api/public/map`;

const north: Region = { id: 'n', name: 'Americana Norte', bounds: { latMin: -22.735, latMax: -22.67, lonMin: -47.4, lonMax: -47.24 } };
const south: Region = { id: 's', name: 'Americana Sul', bounds: { latMin: -22.8, latMax: -22.735, lonMin: -47.4, lonMax: -47.24 } };

function point(id: string, region: Region, status: MapPoint['status']): MapPoint {
  return { publicId: id, region: { id: region.id, name: region.name }, latitude: -22.75, longitude: -47.33, status };
}

async function openMap(): Promise<PanelTest> {
  const test = await startPanel('AGENT', [
    { provide: MAP_CONFIG, useValue: { tileUrl: 'https://tiles.test/{z}/{x}/{y}.png', attribution: '© OpenStreetMap contributors' } },
  ]);
  await test.harness.navigateByUrl('/panel/map');
  await test.stable();
  return test;
}

async function flushMap(test: PanelTest, regions: Region[], points: MapPoint[]): Promise<void> {
  test.http.expectOne(REGIONS).flush(regions);
  test.http.expectOne(`${MAP}?page=0&size=100`).flush({ items: points, page: 0, size: 100, totalItems: points.length, totalPages: points.length ? 1 : 0 });
  await test.stable();
}

describe('MapPage', () => {
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    document.body.innerHTML = '';
  });

  it('scn_rf04_8_loadsRegionsAndPoints', async () => {
    const test = await openMap();
    expect(text(test.root(), '.map-count')).toBe('Carregando mapa…');

    await flushMap(test, [north, south], [point('a', south, 'REGISTERED'), point('b', south, 'IN_PROGRESS'), point('c', north, 'UNDER_REVIEW')]);

    expect(test.title.getTitle()).toBe('Mapa | Denguard');
    expect(text(test.root(), 'h1')).toBe('Mapa');
    expect(text(test.root(), '.map-count')).toBe('3 denúncias em aberto no mapa.');
    expect(test.root().querySelectorAll('path.point-shape')).toHaveLength(3);
    expect(test.root().querySelector('.truncated')).toBeNull();
  });

  it('scn_rf04_8_warnsWhenThePointsAreTruncated', async () => {
    const test = await openMap();
    test.http.expectOne(REGIONS).flush([south]);
    for (let page = 0; page < 10; page++) {
      test.http
        .expectOne(`${MAP}?page=${page}&size=100`)
        .flush({ items: [point(`p${page}`, south, 'REGISTERED')], page, size: 100, totalItems: 1450, totalPages: 15 });
    }
    await test.stable();

    expect(text(test.root(), '.truncated')).toBe('Mostrando 10 de 1.450 denúncias em aberto.');
  });

  it('scn_rf04_11_tableSummarizesAndChoosesTheRegion', async () => {
    const test = await openMap();
    await flushMap(test, [north, south], [point('a', south, 'REGISTERED'), point('b', south, 'REGISTERED'), point('c', south, 'IN_PROGRESS')]);
    const root = test.root();

    expect(text(root, 'table.region-table caption')).toBe('Denúncias em aberto por região');
    expect(texts(root, 'table.region-table thead th')).toEqual(['Região', 'Total', 'Registrada', 'Em análise', 'Em atendimento', 'Ação']);
    const rows = root.querySelectorAll('table.region-table tbody tr');
    expect(texts(rows[0], 'th, td').slice(0, 5)).toEqual(['Americana Norte', '0', '0', '0', '0']);
    expect(texts(rows[1], 'th, td').slice(0, 5)).toEqual(['Americana Sul', '3', '2', '0', '1']);
    expect(root.querySelector('.chosen')).toBeNull();

    const choose = rows[1].querySelector('button') as HTMLButtonElement;
    expect(choose.textContent?.trim()).toBe('Escolher Americana Sul');
    choose.click();
    await test.stable();

    expect(choose.getAttribute('aria-pressed')).toBe('true');
    expect(text(root, '.chosen')).toContain('Região escolhida: Americana Sul');
    expect(root.querySelector('.chosen a')?.getAttribute('href')).toBe('/panel/analyses/new?regionId=s');
    expect(text(root, '.chosen a')).toBe('Analisar esta região');
    expect(root.querySelector('path.region-s')?.classList.contains('selected')).toBe(true);
  });

  it('scn_rf04_11_clickingTheMapAlsoChoosesTheRegion', async () => {
    const test = await openMap();
    await flushMap(test, [north, south], []);

    test.root().querySelector('path.region-n')?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    await test.stable();

    expect(text(test.root(), '.chosen')).toContain('Região escolhida: Americana Norte');
    expect(text(test.root(), '.map-count')).toBe('0 denúncias em aberto no mapa.');
  });

  it('scn_rf04_11_noRegionsShowsAMessage', async () => {
    const test = await openMap();
    await flushMap(test, [], []);

    expect(text(test.root(), '.empty')).toBe('Nenhuma região cadastrada.');
    expect(test.root().querySelector('app-map-view')).toBeNull();
  });

  it('scn_rf04_12_networkAndServerErrors', async () => {
    const test = await openMap();
    test.http.expectOne(REGIONS).error(new ProgressEvent('error'), { status: 0, statusText: '' });
    test.http.expectOne(`${MAP}?page=0&size=100`).flush({ items: [], page: 0, size: 100, totalItems: 0, totalPages: 0 });
    await test.stable();
    expect(text(test.root(), '[role=alert]')).toBe(NETWORK_MESSAGE);
    document.body.innerHTML = '';
    TestBed.inject(HttpTestingController).verify();
    TestBed.resetTestingModule();

    const other = await openMap();
    other.http.expectOne(REGIONS).flush([south]);
    other.http
      .expectOne(`${MAP}?page=0&size=100`)
      .flush({ status: 500, code: 'INTERNAL_ERROR', message: 'x', requestId: 'req-5' }, { status: 500, statusText: 'Server Error' });
    await other.stable();
    expect(text(other.root(), '[role=alert]')).toContain(SERVER_MESSAGE);
    expect(text(other.root(), '[role=alert]')).toContain('Código para suporte: req-5');
  });

  it('scn_rf04_12_publicRoutesNeverReachTheTileHost', async () => {
    const test = await openMap();
    await flushMap(test, [south], [point('a', south, 'REGISTERED')]);

    expect(test.http.match((request) => request.url.startsWith('https://tiles.test'))).toHaveLength(0);
    const tiles = Array.from(test.root().querySelectorAll<HTMLImageElement>('img.leaflet-tile'));
    for (const tile of tiles) {
      expect(tile.src).not.toContain('token');
    }
  });

  it('scn_rnf12_3_legendAndTableAreAccessible', async () => {
    const test = await openMap();
    await flushMap(test, [south], [point('a', south, 'REGISTERED')]);
    const root = test.root();

    expect(texts(root, 'ul.legend li')).toEqual(['Registrada', 'Em análise', 'Em atendimento']);
    const headers = Array.from(root.querySelectorAll('table.region-table th'));
    expect(headers.slice(0, 6).map((th) => th.getAttribute('scope'))).toEqual(['col', 'col', 'col', 'col', 'col', 'col']);
    expect(root.querySelector('table.region-table tbody th')?.getAttribute('scope')).toBe('row');
  });
});
