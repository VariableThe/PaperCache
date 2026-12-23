import { useState, useEffect, useId, useRef, type KeyboardEvent as ReactKeyboardEvent } from 'react'
import { getVersion } from '@tauri-apps/api/app'
import { SETTINGS_KEYS, getShortcut } from './lib/settingsKeys'
import { useAppStore } from './store/useAppStore'
import { useSettingsStore } from './store/useSettingsStore'
import { ShortcutInput } from './components/ShortcutInput'
import { FontPreference } from './components/FontPreference'
import { fontStack, normalizeFont, normalizeFontSize, normalizeFontWeight } from './lib/fonts'
import { McpSettings } from './components/McpSettings'
import './Settings.css'

const settingsTabs = [
  ['appearance', 'Appearance'],
  ['editor', 'Editor'],
  ['shortcuts', 'Shortcuts'],
  ['mcp', 'MCP'],
  ['ai', 'Inline AI'],
  ['system', 'System'],
] as const
type SettingsTab = (typeof settingsTabs)[number][0]

export default function Settings({ onClose }: { onClose?: () => void }) {
  const id = useId()
  const selectedTabRef = useRef<HTMLButtonElement>(null)
  const saveSettingsRef = useRef<HTMLButtonElement>(null)
  const contentRef = useRef<HTMLDivElement>(null)
  const [activeTab, setActiveTab] = useState<SettingsTab>('appearance')

  useEffect(() => {
    const previous = document.activeElement
    selectedTabRef.current?.focus()
    return () => {
      if (previous instanceof HTMLElement && previous.isConnected) previous.focus()
    }
  }, [])

  const changeTab = (name: SettingsTab) => {
    if (name !== activeTab && contentRef.current) contentRef.current.scrollTop = 0
    setActiveTab(name)
  }

  const handleTabKeys = (event: ReactKeyboardEvent<HTMLButtonElement>, index: number) => {
    const last = settingsTabs.length - 1
    const target =
      event.key === 'ArrowRight'
        ? (index + 1) % settingsTabs.length
        : event.key === 'ArrowLeft'
          ? (index + last) % settingsTabs.length
          : event.key === 'Home'
            ? 0
            : event.key === 'End'
              ? last
              : null
    if (target === null) return
    event.preventDefault()
    event.currentTarget.parentElement
      ?.querySelectorAll<HTMLButtonElement>('[role="tab"]')
      [target]?.focus()
    changeTab(settingsTabs[target]![0])
  }

  const handleFocusLoop = (event: ReactKeyboardEvent<HTMLDivElement>) => {
    if (
      event.key !== 'Tab' ||
      event.altKey ||
      event.ctrlKey ||
      event.metaKey ||
      useAppStore.getState().showKeybindsModal
    )
      return

    // These are the first and last interactive controls in Settings. Explicit
    // bounds are independent of collapsed disclosures and hidden panels.
    const boundary = event.shiftKey ? selectedTabRef.current : saveSettingsRef.current
    const destination = event.shiftKey ? saveSettingsRef.current : selectedTabRef.current
    if (boundary && destination && document.activeElement === boundary) {
      event.preventDefault()
      destination.focus()
    }
  }

  const panelProps = (name: SettingsTab) => ({
    className: 'settings-panel',
    role: 'tabpanel',
    'aria-labelledby': `${id}-${name}-tab`,
    id: `${id}-${name}-panel`,
    tabIndex: 0,
    hidden: activeTab !== name,
  })

  const [apiKey, setApiKey] = useState('')
  const [isApiKeySet, setIsApiKeySet] = useState(false)
  const [updateChecking, setUpdateChecking] = useState(false)

  useEffect(() => {
    window.electronAPI
      .getApiKeyStatus()
      .then(setIsApiKeySet)
      .catch(() => {})
  }, [])

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      const { isRecordingShortcut, showKeybindsModal } = useAppStore.getState()
      if (e.key === 'Escape' && !e.defaultPrevented && !isRecordingShortcut && !showKeybindsModal) {
        if (onClose) onClose()
        else window.electronAPI.closeWindow()
      }
    }
    window.addEventListener('keydown', handleKeyDown)
    return () => window.removeEventListener('keydown', handleKeyDown)
  }, [onClose])
  const [apiBaseUrl, setApiBaseUrl] = useState(
    localStorage.getItem(SETTINGS_KEYS.API_BASE_URL) || 'https://openrouter.ai/api/v1'
  )
  const [apiModel, setApiModel] = useState(
    localStorage.getItem(SETTINGS_KEYS.API_MODEL) || 'nvidia/nemotron-3-super-120b-a12b:free'
  )
  const [aiSystemPrompt, setAiSystemPrompt] = useState(
    localStorage.getItem(SETTINGS_KEYS.AI_SYSTEM_PROMPT) ||
      'Please provide a short and concise answer.'
  )

  // Shortcuts
  const isHyprland = useAppStore((state) => state.isHyprland)
  const defaultMod = isHyprland ? 'Alt' : 'CommandOrControl'

  const [shortcutNewNote, setShortcutNewNote] = useState(
    getShortcut(SETTINGS_KEYS.SHORTCUT_NEWNOTE, `${defaultMod}+Shift+N`)
  )
  const [shortcutToggle, setShortcutToggle] = useState(
    getShortcut(SETTINGS_KEYS.SHORTCUT_TOGGLE, `${defaultMod}+Shift+C`)
  )

  // Startup
  const [launchAtStartup, setLaunchAtStartup] = useState(
    localStorage.getItem(SETTINGS_KEYS.LAUNCH_STARTUP) === 'true'
  )

  // Sync launch-at-startup toggle with actual OS state on mount
  useEffect(() => {
    window.electronAPI.getLaunchAtStartup().then((enabled) => {
      setLaunchAtStartup(enabled)
      localStorage.setItem(SETTINGS_KEYS.LAUNCH_STARTUP, enabled.toString())
    })

    const disposeUpdateStatus = window.electronAPI.onUpdateStatus((payload) => {
      if (payload.status === 'checking') {
        setUpdateChecking(true)
      } else {
        setUpdateChecking(false)
        if (payload.status === 'up-to-date') {
          useAppStore.getState().addToast({ message: '✨ PaperCache is up to date.', type: 'info' })
        } else if (payload.status === 'error') {
          useAppStore.getState().addToast({
            message: `Update failed: ${payload.error || 'Unknown error'}`,
            type: 'error',
          })
        } else if (payload.status === 'available') {
          useAppStore
            .getState()
            .addToast({ message: `Downloading update v${payload.version || ''}…`, type: 'info' })
        }
      }
    })
    return () => disposeUpdateStatus()
  }, [])

  const [appVersion, setAppVersion] = useState<string | null>(null)
  useEffect(() => {
    getVersion()
      .then((ver) => setAppVersion(ver))
      .catch(() => {})
  }, [])

  // Appearance State
  const savedInterfaceScale = useSettingsStore((s) => normalizeFontSize(s.interfaceFontSize) / 100)
  const savedInterfaceWeight = useSettingsStore((s) => normalizeFontWeight(s.interfaceFontWeight))
  const initialSettings = useSettingsStore.getState()
  const [fontFamily, setFontFamily] = useState(initialSettings.fontFamily)
  const [noteFontFamily, setNoteFontFamily] = useState(initialSettings.noteFontFamily)
  const [interfaceFontSize, setInterfaceFontSize] = useState(
    normalizeFontSize(initialSettings.interfaceFontSize)
  )
  const [interfaceFontWeight, setInterfaceFontWeight] = useState(
    normalizeFontWeight(initialSettings.interfaceFontWeight)
  )
  const [noteFontSize, setNoteFontSize] = useState(normalizeFontSize(initialSettings.noteFontSize))
  const [noteFontWeight, setNoteFontWeight] = useState(
    normalizeFontWeight(initialSettings.noteFontWeight)
  )
  const [showRulings, setShowRulings] = useState(initialSettings.showRulings)
  const [continueChecklists, setContinueChecklists] = useState(initialSettings.continueChecklists)
  const [themePreset, setThemePreset] = useState(initialSettings.themePreset)
  const [bgType, setBgType] = useState<'preset' | 'color' | 'image'>(
    initialSettings.bgType || 'preset'
  )
  const [bgColor, setBgColor] = useState(initialSettings.bgColor)
  const [bgImage, setBgImage] = useState(initialSettings.bgImage)

  const [textColor, setTextColor] = useState(initialSettings.textColor)
  const [numColor, setNumColor] = useState(initialSettings.numColor)
  const [symColor, setSymColor] = useState(initialSettings.symColor)
  const [aiColor, setAiColor] = useState(initialSettings.aiColor)
  const [mathColor, setMathColor] = useState(initialSettings.mathColor)

  const saveSettings = async () => {
    localStorage.setItem(SETTINGS_KEYS.API_BASE_URL, apiBaseUrl)
    localStorage.setItem(SETTINGS_KEYS.API_MODEL, apiModel)
    localStorage.setItem(SETTINGS_KEYS.AI_SYSTEM_PROMPT, aiSystemPrompt)

    if (apiKey.trim()) {
      try {
        const success = await window.electronAPI.setApiKey(apiKey.trim())
        if (success) {
          setIsApiKeySet(true)
        } else {
          alert('Failed to save API key securely. Check console.')
        }
      } catch (err) {
        // eslint-disable-next-line no-console
        console.error('Failed to save API key:', err)
        alert(`Failed to save API key securely: ${err}`)
      }
    }

    useSettingsStore.getState().setSettings({
      fontFamily: normalizeFont(fontFamily),
      noteFontFamily: normalizeFont(noteFontFamily),
      interfaceFontSize,
      interfaceFontWeight,
      noteFontSize,
      noteFontWeight,
      showRulings,
      continueChecklists,
      themePreset,
      bgType: bgType as 'color' | 'image',
      bgColor,
      bgImage,
      textColor,
      numColor,
      symColor,
      aiColor,
      mathColor,
    })

    // Startup
    localStorage.setItem(SETTINGS_KEYS.LAUNCH_STARTUP, launchAtStartup.toString())
    if (window.electronAPI.setLaunchAtStartup) {
      window.electronAPI.setLaunchAtStartup(launchAtStartup)
    }

    // Shortcuts
    const oldShortcut = getShortcut(SETTINGS_KEYS.SHORTCUT_NEWNOTE, `${defaultMod}+Shift+N`)
    if (window.electronAPI.updateGlobalShortcut) {
      window.electronAPI.updateGlobalShortcut('new-note', oldShortcut, shortcutNewNote)
    }
    localStorage.setItem(SETTINGS_KEYS.SHORTCUT_NEWNOTE, shortcutNewNote)

    const oldToggleShortcut = getShortcut(SETTINGS_KEYS.SHORTCUT_TOGGLE, `${defaultMod}+Shift+C`)
    if (window.electronAPI.updateGlobalShortcut) {
      window.electronAPI.updateGlobalShortcut('toggle', oldToggleShortcut, shortcutToggle)
    }
    localStorage.setItem(SETTINGS_KEYS.SHORTCUT_TOGGLE, shortcutToggle)

    // Dispatch storage event manually for the same window to pick it up immediately
    window.dispatchEvent(new Event('storage'))

    if (onClose) {
      onClose()
    } else {
      window.electronAPI.closeWindow() // actually closes settings window
    }
  }

  const closeSettings = () => {
    if (onClose) {
      onClose()
    } else {
      window.electronAPI.closeWindow()
    }
  }

  const quitApp = () => {
    window.electronAPI.quitApp()
  }

  return (
    <div
      className="settings-container"
      role="dialog"
      aria-modal="true"
      aria-labelledby={`${id}-title`}
      onKeyDownCapture={handleFocusLoop}
      style={
        {
          fontFamily: fontStack(fontFamily),
          fontSize: `${16 * savedInterfaceScale}px`,
          fontWeight: savedInterfaceWeight,
          '--interface-font-scale': savedInterfaceScale,
        } as React.CSSProperties
      }
    >
      <header className="settings-header">
        <div className="settings-eyebrow" data-tauri-drag-region>
          PaperCache
        </div>
        <h2 id={`${id}-title`} data-tauri-drag-region>
          Settings
        </h2>
        <div className="settings-tabs" role="tablist" aria-label="Settings categories">
          {settingsTabs.map(([name, label], index) => (
            <button
              key={name}
              type="button"
              id={`${id}-${name}-tab`}
              role="tab"
              aria-selected={activeTab === name}
              aria-controls={`${id}-${name}-panel`}
              ref={activeTab === name ? selectedTabRef : undefined}
              tabIndex={activeTab === name ? 0 : -1}
              onClick={() => changeTab(name)}
              onKeyDown={(event) => handleTabKeys(event, index)}
            >
              {label}
            </button>
          ))}
        </div>
      </header>

      <div className="settings-content" ref={contentRef}>
        <section {...panelProps('appearance')}>
          <div className="settings-section-heading">
            <h3>Appearance</h3>
            <p>Set how PaperCache looks. Keep your interface and note type separate.</p>
          </div>
          <div className="settings-form-grid">
            <FontPreference
              label="Interface font"
              value={fontFamily}
              onChange={setFontFamily}
              size={interfaceFontSize}
              weight={interfaceFontWeight}
              onSizeChange={setInterfaceFontSize}
              onWeightChange={setInterfaceFontWeight}
            />
            <FontPreference
              label="Note content font"
              value={noteFontFamily}
              onChange={setNoteFontFamily}
              size={noteFontSize}
              weight={noteFontWeight}
              onSizeChange={setNoteFontSize}
              onWeightChange={setNoteFontWeight}
            />
          </div>
          <div className="setting-group settings-inline">
            <label htmlFor={`${id}-rulings`}>Show ruled lines</label>
            <input
              id={`${id}-rulings`}
              type="checkbox"
              checked={showRulings}
              onChange={(event) => setShowRulings(event.target.checked)}
            />
          </div>
          <div className="settings-form-grid">
            <div className="setting-group">
              <label htmlFor={`${id}-background`}>Background type</label>
              <select
                id={`${id}-background`}
                value={bgType}
                onChange={(event) => setBgType(event.target.value as typeof bgType)}
              >
                <option value="preset">Preset theme</option>
                <option value="color">Solid color</option>
                <option value="image">Custom image URL</option>
              </select>
            </div>
            {bgType === 'preset' && (
              <div className="setting-group">
                <label htmlFor={`${id}-theme`}>Theme preset</label>
                <select
                  id={`${id}-theme`}
                  value={themePreset}
                  onChange={(event) => setThemePreset(event.target.value)}
                >
                  <option value="paper-light">Paper Light</option>
                  <option value="grid-dark">Grid Dark</option>
                  <option value="blueprint">Blueprint</option>
                </select>
              </div>
            )}
            {bgType === 'color' && (
              <div className="setting-group color-row">
                <label htmlFor={`${id}-background-color`}>Background color</label>
                <input
                  id={`${id}-background-color`}
                  type="color"
                  value={bgColor}
                  onChange={(event) => setBgColor(event.target.value)}
                />
              </div>
            )}
            {bgType === 'image' && (
              <div className="setting-group">
                <label htmlFor={`${id}-background-url`}>Background image URL</label>
                <input
                  id={`${id}-background-url`}
                  type="text"
                  value={bgImage}
                  onChange={(event) => setBgImage(event.target.value)}
                  placeholder="https://..."
                />
              </div>
            )}
          </div>
          <div className="settings-form-grid settings-colors">
            {(
              [
                ['Main text', textColor, setTextColor],
                ['Numbers', numColor, setNumColor],
                ['Math symbols', symColor, setSymColor],
                ['Math results (autofill)', mathColor, setMathColor],
                ['AI response text', aiColor, setAiColor],
              ] as const
            ).map(([label, value, setColor], index) => (
              <div className="setting-group color-row" key={label}>
                <label htmlFor={`${id}-color-${index}`}>{label}</label>
                <input
                  id={`${id}-color-${index}`}
                  type="color"
                  value={value}
                  onChange={(event) => setColor(event.target.value)}
                />
              </div>
            ))}
          </div>
        </section>

        <section {...panelProps('editor')}>
          <div className="settings-section-heading">
            <h3>Editor</h3>
            <p>Choose what happens as you write.</p>
          </div>
          <div className="setting-group settings-inline">
            <label htmlFor={`${id}-continue-checklists`}>Continue checklists on Enter</label>
            <input
              id={`${id}-continue-checklists`}
              type="checkbox"
              checked={continueChecklists}
              aria-describedby={`${id}-continue-checklists-help`}
              onChange={(event) => setContinueChecklists(event.target.checked)}
            />
          </div>
          <p id={`${id}-continue-checklists-help`}>
            Start another unchecked item after a /check or /checked list item.
          </p>
        </section>

        <section {...panelProps('shortcuts')}>
          <div className="settings-section-heading">
            <h3>Global Shortcuts</h3>
            <p>Open PaperCache or start a note from anywhere.</p>
          </div>
          {activeTab === 'shortcuts' && (
            <>
              <div
                className="setting-group settings-inline"
                role="group"
                aria-labelledby={`${id}-toggle-name`}
              >
                <span id={`${id}-toggle-name`}>Toggle app visibility</span>
                <ShortcutInput value={shortcutToggle} onChange={setShortcutToggle} />
              </div>
              <div
                className="setting-group settings-inline"
                role="group"
                aria-labelledby={`${id}-new-note-name`}
              >
                <span id={`${id}-new-note-name`}>New note (global)</span>
                <ShortcutInput value={shortcutNewNote} onChange={setShortcutNewNote} />
              </div>
            </>
          )}
          <button type="button" onClick={() => useAppStore.getState().setShowKeybindsModal(true)}>
            All keyboard shortcuts
          </button>
        </section>

        <section {...panelProps('mcp')}>{activeTab === 'mcp' && <McpSettings />}</section>

        <section {...panelProps('ai')}>
          <div className="settings-section-heading">
            <h3>AI Configuration</h3>
            <p>These settings apply to inline AI in the editor, not MCP.</p>
          </div>
          <div className="setting-group">
            <label htmlFor={`${id}-api-key`}>API key{isApiKeySet ? ' (set)' : ''}</label>
            <div className="settings-field-with-action">
              <input
                id={`${id}-api-key`}
                type="password"
                value={apiKey}
                onChange={(event) => setApiKey(event.target.value)}
                placeholder={isApiKeySet ? 'Enter new key to replace existing' : 'sk-...'}
                autoComplete="off"
              />
              {isApiKeySet && (
                <button
                  type="button"
                  onClick={async () => {
                    try {
                      const cleared = await window.electronAPI.setApiKey('')
                      if (cleared) {
                        setIsApiKeySet(false)
                        setApiKey('')
                      }
                    } catch {
                      useAppStore
                        .getState()
                        .addToast({ message: 'Could not clear the API key.', type: 'error' })
                    }
                  }}
                >
                  Clear Key
                </button>
              )}
            </div>
          </div>
          <div className="setting-group">
            <label htmlFor={`${id}-api-url`}>API base URL</label>
            <input
              id={`${id}-api-url`}
              type="text"
              value={apiBaseUrl}
              onChange={(event) => setApiBaseUrl(event.target.value)}
              placeholder="https://openrouter.ai/api/v1"
            />
          </div>
          <div className="setting-group">
            <label htmlFor={`${id}-ai-model`}>Model name</label>
            <input
              id={`${id}-ai-model`}
              type="text"
              value={apiModel}
              onChange={(event) => setApiModel(event.target.value)}
              placeholder="nvidia/nemotron-3-super-120b-a12b:free"
            />
          </div>
          <div className="setting-group">
            <label htmlFor={`${id}-system-prompt`}>System instructions</label>
            <textarea
              id={`${id}-system-prompt`}
              value={aiSystemPrompt}
              onChange={(event) => setAiSystemPrompt(event.target.value)}
              rows={3}
            />
          </div>
        </section>

        <section {...panelProps('system')}>
          <div className="settings-section-heading">
            <h3>System</h3>
            <p>Manage PaperCache startup, updates and support.</p>
          </div>
          <div className="setting-group settings-inline">
            <label htmlFor={`${id}-startup`}>Launch PaperCache at startup</label>
            <input
              id={`${id}-startup`}
              type="checkbox"
              checked={launchAtStartup}
              onChange={(event) => setLaunchAtStartup(event.target.checked)}
            />
          </div>
          <div className="settings-about">
            <img src="/icon.png" alt="" width={44} height={44} />
            <div>
              <h4>PaperCache</h4>
              <p>{appVersion ? `Version ${appVersion}` : 'Version unavailable'}</p>
            </div>
          </div>
          <div className="settings-system-actions">
            <button
              type="button"
              disabled={updateChecking}
              onClick={() => {
                setUpdateChecking(true)
                window.electronAPI.checkForUpdates()
              }}
            >
              {updateChecking ? 'Checking…' : 'Check for Updates'}
            </button>
            <button
              type="button"
              onClick={() =>
                window.electronAPI.openExternal(
                  'https://github.com/VariableThe/PaperCache/issues/new'
                )
              }
            >
              Report an issue
            </button>
            <button
              type="button"
              onClick={() => window.electronAPI.openExternal('https://ko-fi.com/thevariable')}
            >
              Support on Ko-fi
            </button>
          </div>
        </section>
      </div>

      <div className="settings-footer">
        <button type="button" className="settings-quit" onClick={quitApp}>
          Quit
        </button>
        <button type="button" onClick={closeSettings}>
          Close Settings
        </button>
        <button
          type="button"
          className="settings-save"
          ref={saveSettingsRef}
          onClick={() => void saveSettings()}
        >
          Save Settings
        </button>
      </div>
    </div>
  )
}
