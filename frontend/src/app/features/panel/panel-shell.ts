import { Component, computed, inject, signal } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';

/** Casca do painel do agente: cabeçalho com o e-mail e o botão Sair, e a área das telas do painel. */
@Component({
  selector: 'app-panel-shell',
  imports: [RouterOutlet],
  templateUrl: './panel-shell.html',
  styleUrl: './panel-shell.css',
})
export class PanelShell {
  private readonly auth = inject(AuthService);

  protected readonly email = computed(() => this.auth.session()?.email ?? '');
  protected readonly leaving = signal(false);

  protected logout(): void {
    this.leaving.set(true);
    this.auth.logout().subscribe();
  }
}
