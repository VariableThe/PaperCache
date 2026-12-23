import { create } from 'zustand'
import { persist } from 'zustand/middleware'
import { DEFAULT_FONT, FONT_SIZE_DEFAULT, FONT_WEIGHT_DEFAULT, normalizeFont } from '../lib/fonts'

export interface SettingsState {
  themePreset: string
  fontFamily: string
  noteFontFamily: string
  interfaceFontSize: number
  interfaceFontWeight: number
  noteFontSize: number
  noteFontWeight: number
  showRulings: boolean
  continueChecklists: boolean
  bgType: 'preset' | 'color' | 'image'
  bgColor: string
  bgImage: string
  textColor: string
  numColor: string
  symColor: string
  aiColor: string
  mathColor: string

  setSettings: (
    settings:
      | Partial<Omit<SettingsState, 'setSettings'>>
      | ((state: SettingsState) => Partial<Omit<SettingsState, 'setSettings'>>)
  ) => void
}

export const useSettingsStore = create<SettingsState>()(
  persist(
    (set) => ({
      themePreset: 'grid-light',
      fontFamily: DEFAULT_FONT,
      noteFontFamily: DEFAULT_FONT,
      interfaceFontSize: FONT_SIZE_DEFAULT,
      interfaceFontWeight: FONT_WEIGHT_DEFAULT,
      noteFontSize: FONT_SIZE_DEFAULT,
      noteFontWeight: FONT_WEIGHT_DEFAULT,
      showRulings: true,
      continueChecklists: false,
      bgType: 'color',
      bgColor: '#ffffff',
      bgImage: '',
      textColor: '#000000',
      numColor: '#8ab4f8',
      symColor: '#ff0000',
      aiColor: '#8b5cf6',
      mathColor: '#10b981',

      setSettings: (settings) =>
        set((state) => ({
          ...state,
          ...(typeof settings === 'function' ? settings(state) : settings),
        })),
    }),
    {
      name: 'papercache-settings-store',
      version: 1,
      migrate: (old) => {
        const previous = old && typeof old === 'object' ? (old as Partial<SettingsState>) : {}
        const fontFamily = normalizeFont(previous.fontFamily)
        return { ...previous, fontFamily, noteFontFamily: fontFamily }
      },
    }
  )
)
