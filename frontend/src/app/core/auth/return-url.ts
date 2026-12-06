/** Destino padrão depois do login. */
export const DEFAULT_AFTER_LOGIN = '/panel';

/**
 * Só aceita caminho interno: começa com `/`, mas não com `//` nem `/\` (que o navegador trata como outro host),
 * e nunca volta ao próprio login. Fora disso, vai para {@link DEFAULT_AFTER_LOGIN} (evita redirecionamento aberto).
 */
export function safeReturnUrl(value: string | null | undefined): string {
  if (!value || !value.startsWith('/') || value.startsWith('//') || value.startsWith('/\\')) {
    return DEFAULT_AFTER_LOGIN;
  }
  if (value === '/login' || value.startsWith('/login?') || value.startsWith('/login/')) {
    return DEFAULT_AFTER_LOGIN;
  }
  return value;
}
