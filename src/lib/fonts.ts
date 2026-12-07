export const DEFAULT_FONT = "'JetBrains Mono', monospace"

export const FONT_PRESETS = [
  [DEFAULT_FONT, 'JetBrains Mono (Default)'],
  ["Menlo, Monaco, 'Courier New', monospace", 'Monospace'],
  ['Inter, system-ui, -apple-system, sans-serif', 'Sans-serif (Modern)'],
  [
    "-apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif",
    'System Default',
  ],
  ["Georgia, Cambria, 'Times New Roman', Times, serif", 'Serif (Classic)'],
] as const

export function isFontPreset(value: string): boolean {
  return FONT_PRESETS.some(([preset]) => preset === value)
}

export function normalizeFont(value: unknown): string {
  if (typeof value !== 'string') return DEFAULT_FONT
  const name = value.trim()
  if (
    !name ||
    name.length > 160 ||
    Array.from(name).some((c) => c.charCodeAt(0) < 32 || c.charCodeAt(0) === 127)
  )
    return DEFAULT_FONT
  return name
}

export function fontStack(value: unknown): string {
  const font = normalizeFont(value)
  if (isFontPreset(font)) return font
  const escaped = font.replace(/[\\"]/g, '\\$&')
  return `"${escaped}", ${DEFAULT_FONT}`
}

export const FONT_SIZE_DEFAULT = 100
export const FONT_SIZE_MIN = 75
export const FONT_SIZE_MAX = 150
export const FONT_WEIGHT_DEFAULT = 400
export const FONT_WEIGHT_MIN = 100
export const FONT_WEIGHT_MAX = 900

export function normalizeFontSize(value: number) {
  return Number.isFinite(value)
    ? Math.round(Math.min(FONT_SIZE_MAX, Math.max(FONT_SIZE_MIN, value)))
    : FONT_SIZE_DEFAULT
}

export function normalizeFontWeight(value: number) {
  return Number.isFinite(value)
    ? Math.round(Math.min(FONT_WEIGHT_MAX, Math.max(FONT_WEIGHT_MIN, value)))
    : FONT_WEIGHT_DEFAULT
}
