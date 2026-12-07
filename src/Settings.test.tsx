import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen, fireEvent, waitFor, act } from '@testing-library/react'
import Settings from './Settings'
import { DEFAULT_FONT, FONT_PRESETS } from './lib/fonts'
import { useSettingsStore } from './store/useSettingsStore'

describe('Settings Component', () => {
  beforeEach(() => {
    useSettingsStore.setState(useSettingsStore.getInitialState(), true)
    localStorage.clear()
    // Mock the electronAPI
    window.electronAPI = {
      ...window.electronAPI,
      getLaunchAtStartup: vi.fn().mockResolvedValue(false),
      setLaunchAtStartup: vi.fn(),
      updateGlobalShortcut: vi.fn(),
      closeWindow: vi.fn(),
      quitApp: vi.fn(),
      getApiKeyStatus: vi.fn().mockResolvedValue(false),
      setApiKey: vi.fn().mockResolvedValue(true),
    } as any // eslint-disable-line @typescript-eslint/no-explicit-any
  })

  it('renders settings headers correctly', async () => {
    await act(async () => {
      render(<Settings />)
    })

    expect(screen.getByText('Settings')).toBeInTheDocument()
    expect(screen.getByText('AI Configuration')).toBeInTheDocument()
    expect(screen.getByText('Global Shortcuts')).toBeInTheDocument()
    expect(screen.getByText('System')).toBeInTheDocument()
    expect(screen.getByText('Appearance')).toBeInTheDocument()
  })

  it('loads API key status from IPC', async () => {
    ;(
      window.electronAPI.getApiKeyStatus as unknown as { mockResolvedValue: (v: boolean) => void }
    ).mockResolvedValue(true)
    await act(async () => {
      render(<Settings />)
    })

    expect(screen.getByText('API Key ✅ (Set)')).toBeInTheDocument()
    expect(screen.getByPlaceholderText('Enter new key to replace existing')).toBeInTheDocument()
  })

  it('updates state when inputs change', async () => {
    await act(async () => {
      render(<Settings />)
    })

    const apiKeyInput = screen.getByPlaceholderText('sk-...')
    fireEvent.change(apiKeyInput, { target: { value: 'sk-new-key' } })

    expect((apiKeyInput as HTMLInputElement).value).toBe('sk-new-key')
  })

  it('saves settings to IPC on Save Settings button click', async () => {
    await act(async () => {
      render(<Settings />)
    })

    const apiKeyInput = screen.getByPlaceholderText('sk-...')
    fireEvent.change(apiKeyInput, { target: { value: 'sk-new-key' } })

    const saveButton = screen.getByText('Save Settings')
    fireEvent.click(saveButton)

    await waitFor(() => {
      expect(window.electronAPI.setApiKey).toHaveBeenCalledWith('sk-new-key')
      expect(window.electronAPI.closeWindow).toHaveBeenCalled()
    })
  })

  it('migrates the prior font to both roles and preserves unrelated settings', async () => {
    const fontFamily = FONT_PRESETS[4][0]
    localStorage.setItem(
      'papercache-settings-store',
      JSON.stringify({
        version: 0,
        state: { fontFamily, showRulings: false },
      })
    )

    await useSettingsStore.persist.rehydrate()

    expect(useSettingsStore.getState()).toMatchObject({
      fontFamily,
      noteFontFamily: fontFamily,
      showRulings: false,
    })
  })

  it('persists separate interface and installed note font choices across reload', async () => {
    await act(async () => {
      render(<Settings />)
    })

    const interfaceFont = FONT_PRESETS[2][0]
    fireEvent.change(screen.getByLabelText('Interface font'), { target: { value: interfaceFont } })
    fireEvent.change(screen.getByLabelText('Note content font'), { target: { value: 'custom' } })
    fireEvent.change(screen.getByLabelText('Note content font name'), {
      target: { value: 'Example Hand' },
    })
    fireEvent.change(screen.getByLabelText(/Interface font size/), { target: { value: '115' } })
    fireEvent.change(screen.getByLabelText(/Interface font weight/), { target: { value: '450' } })
    fireEvent.change(screen.getByLabelText(/Note content font size/), { target: { value: '130' } })
    fireEvent.change(screen.getByLabelText(/Note content font weight/), {
      target: { value: '650' },
    })
    expect(useSettingsStore.getState()).toMatchObject({
      fontFamily: DEFAULT_FONT,
      noteFontFamily: DEFAULT_FONT,
    })
    fireEvent.click(screen.getByText('Save Settings'))

    await waitFor(() => {
      expect(useSettingsStore.getState()).toMatchObject({
        fontFamily: interfaceFont,
        noteFontFamily: 'Example Hand',
        interfaceFontSize: 115,
        interfaceFontWeight: 450,
        noteFontSize: 130,
        noteFontWeight: 650,
      })
    })
    const saved = localStorage.getItem('papercache-settings-store')!
    useSettingsStore.setState(useSettingsStore.getInitialState(), true)
    localStorage.setItem('papercache-settings-store', saved)
    await useSettingsStore.persist.rehydrate()
    expect(useSettingsStore.getState()).toMatchObject({
      fontFamily: interfaceFont,
      noteFontFamily: 'Example Hand',
      interfaceFontSize: 115,
      interfaceFontWeight: 450,
      noteFontSize: 130,
      noteFontWeight: 650,
    })
  })

  it('keeps already independent fonts when loading v0.6.0 settings without size or weight', async () => {
    useSettingsStore.setState(useSettingsStore.getInitialState(), true)
    localStorage.setItem(
      'papercache-settings-store',
      JSON.stringify({
        version: 1,
        state: { fontFamily: DEFAULT_FONT, noteFontFamily: 'Example Hand' },
      })
    )

    await useSettingsStore.persist.rehydrate()
    expect(useSettingsStore.getState()).toMatchObject({
      fontFamily: DEFAULT_FONT,
      noteFontFamily: 'Example Hand',
      interfaceFontSize: 100,
      interfaceFontWeight: 400,
      noteFontSize: 100,
      noteFontWeight: 400,
    })
  })

  it('calls quitApp when Quit PaperCache is clicked', async () => {
    await act(async () => {
      render(<Settings />)
    })

    const quitButton = screen.getByText('Quit')
    fireEvent.click(quitButton)

    expect(window.electronAPI.quitApp).toHaveBeenCalled()
  })
})
