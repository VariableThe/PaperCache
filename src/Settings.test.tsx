import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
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
    expect(screen.getByRole('tab', { name: 'System' })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Appearance' })).toBeInTheDocument()
  })

  it('loads API key status from IPC', async () => {
    ;(
      window.electronAPI.getApiKeyStatus as unknown as { mockResolvedValue: (v: boolean) => void }
    ).mockResolvedValue(true)
    await act(async () => {
      render(<Settings />)
    })

    fireEvent.click(screen.getByRole('tab', { name: 'Inline AI' }))
    expect(screen.getByLabelText('API key (set)')).toBeVisible()
    expect(screen.getByPlaceholderText('Enter new key to replace existing')).toBeInTheDocument()
  })

  it('updates state when inputs change', async () => {
    await act(async () => {
      render(<Settings />)
    })

    fireEvent.click(screen.getByRole('tab', { name: 'Inline AI' }))
    const apiKeyInput = screen.getByLabelText('API key')
    fireEvent.change(apiKeyInput, { target: { value: 'sk-new-key' } })

    expect((apiKeyInput as HTMLInputElement).value).toBe('sk-new-key')
  })

  it('saves settings to IPC on Save Settings button click', async () => {
    await act(async () => {
      render(<Settings />)
    })

    fireEvent.click(screen.getByRole('tab', { name: 'Inline AI' }))
    const apiKeyInput = screen.getByLabelText('API key')
    fireEvent.change(apiKeyInput, { target: { value: 'sk-new-key' } })
    fireEvent.click(screen.getByRole('tab', { name: 'System' }))

    const saveButton = screen.getByText('Save Settings')
    fireEvent.click(saveButton)

    await waitFor(() => {
      expect(window.electronAPI.setApiKey).toHaveBeenCalledWith('sk-new-key')
      expect(window.electronAPI.closeWindow).toHaveBeenCalled()
    })
  })

  it('opts in to checklist continuation and retains the preference across reloads', async () => {
    await act(async () => {
      render(<Settings />)
    })
    fireEvent.click(screen.getByRole('tab', { name: 'Editor' }))
    const checkbox = screen.getByRole('checkbox', { name: 'Continue checklists on Enter' })
    expect(checkbox).not.toBeChecked()
    fireEvent.click(checkbox)
    expect(useSettingsStore.getState().continueChecklists).toBe(false)
    fireEvent.click(screen.getByText('Save Settings'))
    await waitFor(() => expect(useSettingsStore.getState().continueChecklists).toBe(true))
    const saved = localStorage.getItem('papercache-settings-store')!
    await act(async () => {
      useSettingsStore.setState(useSettingsStore.getInitialState(), true)
      localStorage.setItem('papercache-settings-store', saved)
      await useSettingsStore.persist.rehydrate()
    })
    expect(useSettingsStore.getState().continueChecklists).toBe(true)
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

  describe('MCP setup', () => {
    const helper = '/Applications/Insulated Notes.app/Contents/Resources/mcp/papercache-mcp.cjs'
    const folder = `/Users/example/Approved "Mira's notes"`
    let writeText: ReturnType<typeof vi.fn<(text: string) => Promise<void>>>
    let clipboard: PropertyDescriptor | undefined

    beforeEach(() => {
      vi.mocked(window.electronAPI.getMcpBundle).mockReset().mockResolvedValue({
        status: 'available',
        path: helper,
      })
      vi.mocked(window.electronAPI.chooseMcpFolder).mockReset().mockResolvedValue(folder)
      writeText = vi.fn<(text: string) => Promise<void>>().mockResolvedValue(undefined)
      clipboard = Object.getOwnPropertyDescriptor(navigator, 'clipboard')
      Object.defineProperty(navigator, 'clipboard', { configurable: true, value: { writeText } })
    })

    afterEach(() => {
      if (clipboard) Object.defineProperty(navigator, 'clipboard', clipboard)
      else Reflect.deleteProperty(navigator, 'clipboard')
    })

    async function showSetup() {
      await act(async () => render(<Settings />))
      expect(window.electronAPI.getMcpBundle).not.toHaveBeenCalled()
      fireEvent.click(screen.getByRole('tab', { name: 'MCP' }))
      expect(await screen.findByText(helper)).toBeVisible()
      expect(screen.getByText(/Nothing connects automatically/)).toBeVisible()
      expect(window.electronAPI.chooseMcpFolder).not.toHaveBeenCalled()
      expect(writeText).not.toHaveBeenCalled()
      fireEvent.click(screen.getByRole('button', { name: 'Set up MCP' }))
    }

    it('gates copying on a chosen folder and never persists or connects it', async () => {
      await showSetup()
      expect(screen.getByRole('button', { name: 'Copy for my agent' })).toBeDisabled()
      fireEvent.click(screen.getByRole('button', { name: 'Choose folder…' }))
      expect(await screen.findByText(folder)).toBeVisible()
      fireEvent.click(screen.getByRole('tab', { name: 'Inline AI' }))
      fireEvent.change(screen.getByLabelText(/API key/), { target: { value: 'private-test-key' } })
      fireEvent.click(screen.getByRole('tab', { name: 'MCP' }))
      fireEvent.click(await screen.findByRole('button', { name: 'Set up MCP' }))
      expect(screen.queryByText(folder)).not.toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Copy for my agent' })).toBeDisabled()
      fireEvent.click(screen.getByRole('button', { name: 'Choose folder…' }))
      await screen.findByText(folder)
      fireEvent.click(screen.getByRole('button', { name: 'Copy for my agent' }))
      expect(await screen.findByText('Copied to the clipboard.')).toBeVisible()
      const prompt = writeText.mock.calls[0]![0]
      expect(prompt).toContain(helper)
      expect(prompt).toContain(JSON.stringify(folder))
      expect(prompt).not.toContain('private-test-key')
      expect(window.electronAPI.setApiKey).not.toHaveBeenCalled()
      expect(window.electronAPI.openExternal).not.toHaveBeenCalled()
      expect(window.electronAPI.setLaunchAtStartup).not.toHaveBeenCalled()
      expect(window.electronAPI.saveNote).not.toHaveBeenCalled()
      expect(vi.mocked(localStorage.setItem).mock.calls.flat().join(' ')).not.toContain(
        '/Users/example/Approved'
      )
    })

    it('keeps clipboard failure copyable and rejects an invalid Node override', async () => {
      writeText.mockRejectedValueOnce(new Error('Clipboard unavailable'))
      await showSetup()
      fireEvent.click(screen.getByRole('button', { name: 'Choose folder…' }))
      await screen.findByText(folder)
      fireEvent.click(screen.getByText(/What if my client can’t find Node/))
      const command = screen.getByLabelText(/Node executable path/)
      fireEvent.change(command, { target: { value: 'node --version' } })
      expect(command).toHaveAttribute('aria-invalid', 'true')
      expect(screen.getByRole('button', { name: 'Copy for my agent' })).toBeDisabled()
      fireEvent.change(command, { target: { value: '/opt/homebrew/bin/node' } })
      fireEvent.change(screen.getByLabelText('Setup format'), { target: { value: 'toml' } })
      fireEvent.click(screen.getByRole('button', { name: 'Copy Codex TOML' }))
      expect(await screen.findByText(/Copy the selected text manually/)).toBeVisible()
      const generated = screen.getByRole('textbox', {
        name: 'Generated setup text',
      }) as HTMLTextAreaElement
      expect(generated).toHaveFocus()
      expect(generated.selectionEnd).toBe(generated.value.length)
      expect(generated.value).toContain('command = "/opt/homebrew/bin/node"')
      fireEvent.click(screen.getByRole('button', { name: 'Clear setup draft' }))
      expect(screen.queryByText(folder)).not.toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Set up MCP' })).toHaveFocus()
    })

    it('keeps a cancelled folder choice unchanged and clears a rejected replacement', async () => {
      await showSetup()
      fireEvent.click(screen.getByRole('button', { name: 'Choose folder…' }))
      await screen.findByText(folder)
      vi.mocked(window.electronAPI.chooseMcpFolder).mockResolvedValueOnce(null)
      fireEvent.click(screen.getByRole('button', { name: 'Change folder…' }))
      expect(await screen.findByRole('button', { name: 'Change folder…' })).toBeEnabled()
      expect(screen.getByText(folder)).toBeVisible()
      vi.mocked(window.electronAPI.chooseMcpFolder).mockRejectedValueOnce(new Error('Rejected'))
      fireEvent.click(screen.getByRole('button', { name: 'Change folder…' }))
      expect(await screen.findByRole('alert')).toHaveTextContent('That folder could not be used')
      expect(screen.queryByText(folder)).not.toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Copy for my agent' })).toBeDisabled()
    })

    it.each(['missing', 'appImage', 'unsupportedPath'] as const)(
      'offers no client setup when the resource status is %s',
      async (status) => {
        vi.mocked(window.electronAPI.getMcpBundle).mockResolvedValueOnce({ status })
        await act(async () => render(<Settings />))
        await act(async () => fireEvent.click(screen.getByRole('tab', { name: 'MCP' })))
        expect(screen.queryByRole('button', { name: 'Set up MCP' })).not.toBeInTheDocument()
        expect(screen.queryByText(helper)).not.toBeInTheDocument()
        expect(window.electronAPI.chooseMcpFolder).not.toHaveBeenCalled()
      }
    )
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
