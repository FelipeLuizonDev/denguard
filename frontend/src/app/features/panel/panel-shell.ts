import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';

/** Casca do painel do agente: cabeçalho com o e-mail e o botão Sair, navegação entre seções e a área das telas. */
@Component({
  selector: 'app-panel-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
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
