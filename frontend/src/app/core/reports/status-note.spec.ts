import { NOTE_MAX_LENGTH, codePointLength, excerpt, noteProblem } from './status-note';

describe('status-note', () => {
  it('scn_rf07_17_emptyOrBlankNoteIsRequired', () => {
    expect(noteProblem('')).toBe('required');
    expect(noteProblem('   \n\t ')).toBe('required');
  });

  it('scn_rf07_17_noteLimitCountsCodePointsAfterTrim', () => {
    const emoji = '🦟';
    expect(NOTE_MAX_LENGTH).toBe(500);
    expect(codePointLength(emoji)).toBe(1);
    expect(noteProblem('x')).toBeNull();
    expect(noteProblem('a'.repeat(NOTE_MAX_LENGTH))).toBeNull();
    expect(noteProblem(emoji.repeat(NOTE_MAX_LENGTH))).toBeNull();
    expect(noteProblem(`  ${'a'.repeat(NOTE_MAX_LENGTH)}  `)).toBeNull();
    expect(noteProblem('a'.repeat(NOTE_MAX_LENGTH + 1))).toBe('tooLong');
  });

  it('scn_rf07_11_excerptCutsAt80CodePoints', () => {
    expect(excerpt('curta')).toBe('curta');
    expect(excerpt('a'.repeat(80))).toBe('a'.repeat(80));
    expect(excerpt('🦟'.repeat(81))).toBe(`${'🦟'.repeat(80)}…`);
    expect(excerpt('  linha um\nlinha dois  ')).toBe('linha um linha dois');
  });
});
