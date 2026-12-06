import { Component, DestroyRef, ElementRef, ViewEncapsulation, afterNextRender, effect, inject, input, output, signal, viewChild } from '@angular/core';
import * as L from 'leaflet';
import { MAP_CONFIG } from '../../core/map/map-config';
import { isOpenStatus, pointStyle, regionCorners } from '../../core/map/map-data';
import { MapPoint, Region } from '../../core/map/map-models';

/**
 * Único componente que conhece o Leaflet. Recebe regiões, pontos e a região escolhida já prontos e avisa a
 * região clicada. Os balões são montados com `textContent`: nada da API vira HTML.
 */
@Component({
  selector: 'app-map-view',
  template: `<div #canvas class="map-canvas" role="region" aria-label="Mapa das denúncias em aberto"></div>`,
  styleUrl: './map-view.css',
  encapsulation: ViewEncapsulation.None,
})
export class MapView {
  private readonly config = inject(MAP_CONFIG);
  private readonly canvas = viewChild.required<ElementRef<HTMLElement>>('canvas');

  readonly regions = input.required<Region[]>();
  readonly points = input.required<MapPoint[]>();
  readonly selectedRegionId = input<string | null>(null);
  readonly regionSelected = output<Region>();

  private readonly map = signal<L.Map | null>(null);
  private regionLayer: L.LayerGroup | undefined;
  private pointLayer: L.LayerGroup | undefined;
  private readonly rectangles = new Map<string, L.Rectangle>();
  private bounds: L.LatLngBounds | null = null;
  /** O agente já mexeu no mapa: mudanças de tamanho não reenquadram mais as regiões. */
  private touched = false;

  constructor() {
    let resize: ResizeObserver | undefined;
    afterNextRender(() => {
      const element = this.canvas().nativeElement;
      const map = L.map(element, { scrollWheelZoom: false });
      L.tileLayer(this.config.tileUrl, { attribution: this.config.attribution, maxZoom: 19 }).addTo(map);
      this.regionLayer = L.layerGroup().addTo(map);
      this.pointLayer = L.layerGroup().addTo(map);
      for (const type of ['pointerdown', 'wheel', 'keydown']) {
        element.addEventListener(type, () => (this.touched = true), { once: true });
      }
      // O tamanho final do contêiner só sai depois do CSS e do layout; recalcula e reenquadra quando muda.
      if (typeof ResizeObserver !== 'undefined') {
        resize = new ResizeObserver(() => {
          map.invalidateSize();
          this.frame(map);
        });
        resize.observe(element);
      }
      this.map.set(map);
    });
    inject(DestroyRef).onDestroy(() => {
      resize?.disconnect();
      this.map()?.remove();
    });

    effect(() => {
      const map = this.map();
      if (map) {
        this.drawRegions(map, this.regions());
      }
    });
    effect(() => {
      if (this.map()) {
        this.drawPoints(this.points());
      }
    });
    effect(() => {
      const selected = this.selectedRegionId();
      if (this.map()) {
        this.highlight(selected);
      }
    });
  }

  private drawRegions(map: L.Map, regions: Region[]): void {
    this.regionLayer?.clearLayers();
    this.rectangles.clear();
    for (const region of regions) {
      const rectangle = L.rectangle(regionCorners(region), {
        className: `region-shape region-${region.id}`,
        color: '#0b5d4b',
        weight: 2,
        fillOpacity: 0.08,
      });
      rectangle.bindPopup(() => popup([['Região', region.name]]));
      rectangle.on('click', () => this.regionSelected.emit(region));
      rectangle.addTo(this.regionLayer as L.LayerGroup);
      this.rectangles.set(region.id, rectangle);
    }
    this.bounds = regions.length > 0 ? L.latLngBounds(regions.flatMap(regionCorners)) : null;
    this.frame(map);
    this.highlight(this.selectedRegionId());
  }

  /** Enquadra todas as regiões, enquanto o agente não mexeu no mapa. */
  private frame(map: L.Map): void {
    if (this.bounds && !this.touched) {
      map.fitBounds(this.bounds);
    }
  }

  private drawPoints(points: MapPoint[]): void {
    this.pointLayer?.clearLayers();
    for (const point of points) {
      if (!isOpenStatus(point.status)) {
        continue;
      }
      const style = pointStyle(point.status);
      L.circleMarker([point.latitude, point.longitude], {
        className: `point-shape point-${point.status}`,
        radius: 7,
        color: '#ffffff',
        weight: 2,
        fillColor: style.color,
        fillOpacity: 0.9,
      })
        .bindPopup(() =>
          popup([
            ['Status', style.label],
            ['Região', point.region.name],
          ]),
        )
        .addTo(this.pointLayer as L.LayerGroup);
    }
  }

  private highlight(selectedId: string | null): void {
    for (const [id, rectangle] of this.rectangles) {
      const chosen = id === selectedId;
      rectangle.setStyle({ weight: chosen ? 4 : 2, fillOpacity: chosen ? 0.2 : 0.08 });
      rectangle.getElement()?.classList.toggle('selected', chosen);
    }
  }
}

/** Conteúdo do balão montado com `textContent`, linha a linha. */
function popup(lines: [string, string][]): HTMLElement {
  const container = document.createElement('div');
  for (const [label, value] of lines) {
    const line = document.createElement('p');
    const strong = document.createElement('strong');
    strong.textContent = `${label}: `;
    line.append(strong, document.createTextNode(value));
    container.append(line, document.createTextNode('\n'));
  }
  return container;
}
