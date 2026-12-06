import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MAP_CONFIG } from '../../core/map/map-config';
import { MapPoint, Region } from '../../core/map/map-models';
import { MapView } from './map-view';

const south: Region = { id: 's', name: 'Americana Sul', bounds: { latMin: -22.8, latMax: -22.735, lonMin: -47.4, lonMax: -47.24 } };
const tricky: Region = { id: 't', name: '<img src=x onerror=alert(1)>', bounds: { latMin: -22.735, latMax: -22.67, lonMin: -47.4, lonMax: -47.24 } };

const points: MapPoint[] = [
  { publicId: 'p1', region: { id: 's', name: 'Americana Sul' }, latitude: -22.75, longitude: -47.33, status: 'REGISTERED' },
  { publicId: 'p2', region: { id: 's', name: 'Americana Sul' }, latitude: -22.76, longitude: -47.3, status: 'IN_PROGRESS' },
];

@Component({
  imports: [MapView],
  template: `<app-map-view
    [regions]="regions()"
    [points]="points()"
    [selectedRegionId]="selected()"
    (regionSelected)="chosen.push($event.id)"
  />`,
})
class Host {
  readonly regions = signal<Region[]>([south, tricky]);
  readonly points = signal<MapPoint[]>(points);
  readonly selected = signal<string | null>(null);
  readonly chosen: string[] = [];
}

async function render() {
  TestBed.configureTestingModule({
    imports: [Host],
    providers: [{ provide: MAP_CONFIG, useValue: { tileUrl: 'https://tiles.test/{z}/{x}/{y}.png', attribution: '© OpenStreetMap contributors' } }],
  });
  const fixture = TestBed.createComponent(Host);
  document.body.appendChild(fixture.nativeElement);
  await fixture.whenStable();
  return { fixture, host: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
}

function click(element: Element | null): void {
  element?.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
}

describe('MapView', () => {
  afterEach(() => (document.body.innerHTML = ''));

  it('scn_rf04_10_drawsOneRectanglePerRegionAndOneCirclePerPoint', async () => {
    const { el } = await render();

    expect(el.querySelectorAll('path.region-shape')).toHaveLength(2);
    expect(el.querySelectorAll('path.point-shape')).toHaveLength(2);
    expect(el.querySelectorAll('path.point-REGISTERED')).toHaveLength(1);
    expect(el.querySelectorAll('path.point-IN_PROGRESS')).toHaveLength(1);
  });

  it('scn_rf04_10_showsTheAttributionOfTheTileServer', async () => {
    const { el } = await render();

    expect(el.querySelector('.leaflet-control-attribution')?.textContent).toContain('© OpenStreetMap contributors');
  });

  it('scn_rf04_10_clickingARegionEmitsIt', async () => {
    const { el, host } = await render();

    click(el.querySelector('path.region-s'));

    expect(host.chosen).toEqual(['s']);
  });

  it('scn_rf04_10_popupsAreTextOnly', async () => {
    const { el } = await render();

    click(el.querySelector('path.region-t'));
    const regionPopup = el.querySelector('.leaflet-popup-content');
    expect(regionPopup?.textContent).toContain('<img src=x onerror=alert(1)>');
    expect(regionPopup?.querySelector('img')).toBeNull();

    click(el.querySelector('path.point-REGISTERED'));
    const pointPopup = el.querySelector('.leaflet-popup-content');
    expect(pointPopup?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Status: Registrada Região: Americana Sul');
  });

  it('scn_rf04_10_highlightsTheSelectedRegionAndRedrawsOnNewData', async () => {
    const { el, host, fixture } = await render();

    host.selected.set('s');
    await fixture.whenStable();
    expect(el.querySelector('path.region-s')?.classList.contains('selected')).toBe(true);
    expect(el.querySelector('path.region-t')?.classList.contains('selected')).toBe(false);

    host.points.set([points[0]]);
    await fixture.whenStable();
    expect(el.querySelectorAll('path.point-shape')).toHaveLength(1);
  });

  it('scn_rnf12_3_mapIsALabelledRegion', async () => {
    const { el } = await render();
    const map = el.querySelector('[role=region]');

    expect(map?.getAttribute('aria-label')).toBe('Mapa das denúncias em aberto');
  });
});
