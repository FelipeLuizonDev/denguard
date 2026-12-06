import { defineConfig } from 'vitest/config';

// Configuração extra do Vitest usada pelo `ng test` (runnerConfig). A meta de cobertura vale para o núcleo
// (sessão, interceptor, guards e leitura de erro): 80% de linhas, como o RNF15 no domínio do backend (T1.14, P7).
export default defineConfig({
  test: {
    coverage: {
      provider: 'v8',
      reporter: ['text-summary', 'html'],
      thresholds: {
        'src/app/core/**': { lines: 80 },
      },
    },
  },
});
