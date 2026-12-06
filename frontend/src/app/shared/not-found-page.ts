import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

/** Página para endereços que não existem no painel. */
@Component({
  selector: 'app-not-found-page',
  imports: [RouterLink],
  template: `
    <main id="main" class="not-found">
      <h1>Página não encontrada</h1>
      <p>O endereço que você abriu não existe no painel.</p>
      <a routerLink="/">Voltar ao início</a>
    </main>
  `,
  styles: `
    .not-found {
      max-width: 40rem;
      margin: 0 auto;
      padding: var(--space-5) var(--space-4);
    }
  `,
})
export class NotFoundPage {}
