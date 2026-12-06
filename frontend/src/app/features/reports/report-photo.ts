import { Component, DestroyRef, effect, inject, input, signal, untracked } from '@angular/core';
import { Subscription } from 'rxjs';
import { ReportApi } from '../../core/reports/report-api';
import { PHOTO_ERROR } from '../../core/reports/report-messages';

/**
 * Foto da denúncia. A rota exige token, então a imagem vem como `Blob` pelo `HttpClient` e é mostrada por uma
 * URL de objeto, revogada ao trocar de denúncia ou sair da tela. Nada é guardado em armazenamento do navegador.
 */
@Component({
  selector: 'app-report-photo',
  template: `
    @if (objectUrl(); as src) {
      <figure>
        <img [src]="src" alt="Foto enviada pelo cidadão" />
      </figure>
    } @else if (failed()) {
      <p class="photo-error">{{ errorMessage }}</p>
    } @else {
      <p class="photo-loading">Carregando foto…</p>
    }
  `,
  styles: `
    figure {
      margin: 0;
    }

    img {
      display: block;
      max-width: 100%;
      max-height: 28rem;
      border-radius: var(--radius);
      border: 1px solid var(--color-border);
    }

    .photo-error,
    .photo-loading {
      color: var(--color-muted);
    }
  `,
})
export class ReportPhoto {
  private readonly api = inject(ReportApi);

  readonly photoUrl = input.required<string>();

  protected readonly objectUrl = signal<string | null>(null);
  protected readonly failed = signal(false);
  protected readonly errorMessage = PHOTO_ERROR;
  private request: Subscription | undefined;

  constructor() {
    effect(() => {
      const photoUrl = this.photoUrl();
      untracked(() => this.load(photoUrl));
    });
    inject(DestroyRef).onDestroy(() => {
      this.request?.unsubscribe();
      this.release();
    });
  }

  private load(photoUrl: string): void {
    this.request?.unsubscribe();
    this.release();
    this.failed.set(false);
    this.request = this.api.photo(photoUrl).subscribe({
      next: (blob) => this.objectUrl.set(URL.createObjectURL(blob)),
      error: () => this.failed.set(true),
    });
  }

  private release(): void {
    const current = this.objectUrl();
    if (current) {
      URL.revokeObjectURL(current);
      this.objectUrl.set(null);
    }
  }
}
