import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Observable, catchError, forkJoin, map, of } from 'rxjs';
import { ApiProblem, readApiError } from '../../core/api/api-error';
import { MAP_STATUSES, countByRegion, pointStyle } from '../../core/map/map-data';
import { MapPoint, Region } from '../../core/map/map-models';
import { PointsLoad, PublicMapApi } from '../../core/map/public-map-api';
import { MapView } from './map-view';

type Loaded<T> = { ok: true; value: T } | { ok: false; problem: ApiProblem };

/** Converte o erro em valor, para uma rota que falha não cancelar a outra. */
function settle<T>(source: Observable<T>): Observable<Loaded<T>> {
  return source.pipe(
    map((value): Loaded<T> => ({ ok: true, value })),
    catchError((error: unknown) => of<Loaded<T>>({ ok: false, problem: readApiError(error) })),
  );
}

/**
 * Mapa do painel (RF04 no painel, T1.16): regiões e denúncias em aberto, com a tabela por região como
 * alternativa acessível ao mapa. Escolher uma região leva ao pedido de análise (RF09).
 */
@Component({
  selector: 'app-map-page',
  imports: [MapView, RouterLink],
  templateUrl: './map-page.html',
  styleUrl: './map-page.css',
})
export class MapPage implements OnInit {
  private readonly api = inject(PublicMapApi);

  protected readonly legend = MAP_STATUSES.map((status) => ({ status, ...pointStyle(status) }));

  protected readonly loading = signal(true);
  protected readonly problem = signal<ApiProblem | null>(null);
  protected readonly regions = signal<Region[]>([]);
  protected readonly load = signal<PointsLoad | null>(null);
  protected readonly selected = signal<Region | null>(null);

  protected readonly points = computed<MapPoint[]>(() => this.load()?.points ?? []);
  protected readonly rows = computed(() => countByRegion(this.regions(), this.points()));

  ngOnInit(): void {
    forkJoin([settle(this.api.regions()), settle(this.api.openPoints())]).subscribe(([regions, points]) => {
      this.loading.set(false);
      if (!regions.ok) {
        this.problem.set(regions.problem);
      } else if (!points.ok) {
        this.problem.set(points.problem);
      } else {
        this.regions.set(regions.value);
        this.load.set(points.value);
      }
    });
  }

  /** Texto da região viva: carregando ou quantas denúncias estão no mapa. */
  protected countMessage(): string {
    if (this.loading()) {
      return 'Carregando mapa…';
    }
    const load = this.load();
    if (!load) {
      return '';
    }
    const total = load.points.length;
    return total === 1 ? '1 denúncia em aberto no mapa.' : `${total} denúncias em aberto no mapa.`;
  }

  protected truncatedMessage(load: PointsLoad): string {
    const shown = load.points.length.toLocaleString('pt-BR');
    return `Mostrando ${shown} de ${load.totalItems.toLocaleString('pt-BR')} denúncias em aberto.`;
  }

  protected choose(region: Region): void {
    this.selected.set(region);
  }
}
