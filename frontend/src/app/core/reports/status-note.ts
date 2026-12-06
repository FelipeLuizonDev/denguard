/** Tamanho máximo da observação, em pontos de código, como o `StatusNote` do backend. */
export const NOTE_MAX_LENGTH = 500;

/** Tamanho máximo do trecho da descrição mostrado na fila. */
export const EXCERPT_LENGTH = 80;

/** Problema da observação que o painel confere antes de enviar; caracteres de controle ficam com o servidor. */
export type NoteProblem = 'required' | 'tooLong';

/** Conta pontos de código (um emoji conta 1), não unidades UTF-16. */
export function codePointLength(text: string): number {
  return Array.from(text).length;
}

/** Confere a observação já aparada nas pontas: obrigatória e com até 500 pontos de código. */
export function noteProblem(note: string): NoteProblem | null {
  const length = codePointLength(note.trim());
  if (length === 0) {
    return 'required';
  }
  return length > NOTE_MAX_LENGTH ? 'tooLong' : null;
}

/** Início da descrição para a fila: espaços juntados numa linha e corte em 80 pontos de código com "…". */
export function excerpt(text: string, max = EXCERPT_LENGTH): string {
  const points = Array.from(text.trim().replace(/\s+/g, ' '));
  return points.length > max ? `${points.slice(0, max).join('')}…` : points.join('');
}
