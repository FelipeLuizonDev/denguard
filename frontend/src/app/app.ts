import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';

/** Raiz do painel: só a área onde as rotas são exibidas. */
@Component({
  imports: [RouterOutlet],
  selector: 'app-root',
  templateUrl: './app.html',
})
export class App {}
