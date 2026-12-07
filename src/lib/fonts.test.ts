import { describe, expect, it } from 'vitest'
import { DEFAULT_FONT, FONT_PRESETS, fontStack, normalizeFont } from './fonts'

describe('fontStack', () => {
  it('keeps the existing preset stacks', () => {
    for (const [stack] of FONT_PRESETS) expect(fontStack(stack)).toBe(stack)
  })

  it('uses installed names as one family with a default fallback', () => {
    expect(fontStack(' Example Hand ')).toBe(`"Example Hand", ${DEFAULT_FONT}`)
    expect(fontStack('A, B')).toBe(`"A, B", ${DEFAULT_FONT}`)
    expect(fontStack('文字')).toBe(`"文字", ${DEFAULT_FONT}`)
  })

  it('escapes quotes and backslashes instead of treating the name as a CSS stack', () => {
    expect(fontStack(String.raw`Acme "Display"\Regular`)).toBe(
      String.raw`"Acme \"Display\"\\Regular", ` + DEFAULT_FONT
    )
  })

  it('falls back on empty, oversized, and invalid persisted values', () => {
    for (const value of [undefined, '', ' '.repeat(10), 'x'.repeat(161), 'A\nB', 7]) {
      expect(normalizeFont(value)).toBe(DEFAULT_FONT)
    }
  })
})
