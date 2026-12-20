import { useRef, useEffect, lazy, Suspense } from 'react'
import { getVersion } from '@tauri-apps/api/app'

import './App.css'
const GraphView = lazy(() => import('./GraphView'))
import { RemindersPage } from './components/RemindersPage'
import { TimersPage } from './components/TimersPage'
import { KeybindsModal } from './components/KeybindsModal'

import { useAppStore } from './store/useAppStore'
import { useSettingsStore } from './store/useSettingsStore'
import { fontStack, normalizeFontSize, normalizeFontWeight } from './lib/fonts'
import { useTimerStore } from './store/useTimerStore'
import { listen } from '@tauri-apps/api/event'

import { createNote } from './lib/noteActions'
import { useNoteStorage } from './hooks/useNoteStorage'
import { useVariables } from './hooks/useVariables'
import { useReminders } from './hooks/useReminders'
import { useGlobalHotkey } from './hooks/useGlobalHotkey'

import { NoteSearch } from './components/NoteSearch'
import { MainActionMenu } from './components/MainActionMenu'
import { NoteTitleBar } from './components/NoteTitleBar'
import { Editor, type EditorRef } from './components/Editor'
import Settings from './Settings'

const TOAST_TIMEOUT_MS = 5000
const MODAL_Z_INDEX = 9999
const KEYBINDS_Z_INDEX = 10000
const TOAST_Z_INDEX = 99999

function App() {
  const notes = useAppStore((state) => state.notes)
  const setNotes = useAppStore((state) => state.setNotes)
  const currentNoteIndex = useAppStore((state) => state.currentNoteIndex)
  const setCurrentNoteIndex = useAppStore((state) => state.setCurrentNoteIndex)
  const showGraphView = useAppStore((state) => state.showGraphView)
  const setShowGraphView = useAppStore((state) => state.setShowGraphView)
  const showRemindersView = useAppStore((state) => state.showRemindersView)
  const setShowRemindersView = useAppStore((state) => state.setShowRemindersView)
  const showTimersView = useAppStore((state) => state.showTimersView)
  const setShowTimersView = useAppStore((state) => state.setShowTimersView)
  const toasts = useAppStore((state) => state.toasts)
  const removeToast = useAppStore((state) => state.removeToast)
  const setShowMainActionMenu = useAppStore((state) => state.setShowMainActionMenu)
  const showSettingsModal = useAppStore((state) => state.showSettingsModal)
  const setShowSettingsModal = useAppStore((state) => state.setShowSettingsModal)
  const showKeybindsModal = useAppStore((state) => state.showKeybindsModal)
  const setShowKeybindsModal = useAppStore((state) => state.setShowKeybindsModal)

  const themePreset = useSettingsStore((s) => s.themePreset)
  const fontFamily = useSettingsStore((s) => fontStack(s.fontFamily))
  const noteFontFamily = useSettingsStore((s) => fontStack(s.noteFontFamily))
  const interfaceFontSize = useSettingsStore((s) => normalizeFontSize(s.interfaceFontSize))
  const interfaceFontWeight = useSettingsStore((s) => normalizeFontWeight(s.interfaceFontWeight))
  const noteFontSize = useSettingsStore((s) => normalizeFontSize(s.noteFontSize))
  const noteFontWeight = useSettingsStore((s) => normalizeFontWeight(s.noteFontWeight))
  const showRulings = useSettingsStore((s) => s.showRulings)
  const bgType = useSettingsStore((s) => s.bgType)
  const bgColor = useSettingsStore((s) => s.bgColor)
  const bgImage = useSettingsStore((s) => s.bgImage)
  const textColor = useSettingsStore((s) => s.textColor)
  const numColor = useSettingsStore((s) => s.numColor)

  const editorRef = useRef<EditorRef>(null)

  const { status, retry } = useNoteStorage()
  const hasNote = status === 'ready' && Boolean(notes[currentNoteIndex])
  useVariables()
  useReminders()
  useGlobalHotkey(status === 'ready')

  useEffect(() => {
    window.electronAPI.checkForUpdates()
    window.electronAPI.restoreWindowState()
    window.electronAPI.isHyprland().then((isHyp) => {
      useAppStore.getState().setIsHyprland(isHyp)
    })

    const disposeUpdateStatus = window.electronAPI.onUpdateStatus((payload) => {
      if (payload.status === 'ready') {
        useAppStore.getState().addToast({
          message: '✨ A new update is ready to install.',
          type: 'info',
          actionLabel: 'Restart Now',
          onAction: () => {
            window.electronAPI.restartApp()
          },
        })
      }
    })

    useTimerStore.getState().cleanExpiredTimers()

    let unlistenTimer: (() => void) | undefined
    let isUnmounted = false
    listen<string>('timer-complete', (event) => {
      const id = event.payload
      useTimerStore.getState().completeTimer(id)
      const t = useTimerStore.getState().timers.find((x) => x.id === id)
      useAppStore
        .getState()
        .addToast({ message: `⏱ Timer done: ${t?.label || ''}`, type: 'success' })
    }).then((fn) => {
      if (isUnmounted) fn()
      else unlistenTimer = fn
    })

    return () => {
      isUnmounted = true
      disposeUpdateStatus()
      unlistenTimer?.()
    }
  }, [])

  const toastTimersRef = useRef<Map<string, ReturnType<typeof setTimeout>>>(new Map())
  useEffect(() => {
    const timers = toastTimersRef.current
    const currentIds = new Set(toasts.map((t) => t.id))

    for (const [id, timer] of timers) {
      if (!currentIds.has(id)) {
        clearTimeout(timer)
        timers.delete(id)
      }
    }

    for (const toast of toasts) {
      if (!timers.has(toast.id)) {
        if (!toast.actionLabel) {
          timers.set(
            toast.id,
            setTimeout(() => removeToast(toast.id), TOAST_TIMEOUT_MS)
          )
        }
      }
    }
  }, [toasts, removeToast])

  // Show a bundled guide at startup, never when a later edit or deletion
  // changes the list. A late version response must not replace the selection.
  useEffect(() => {
    if (status !== 'ready') return
    const initial = useAppStore.getState()
    if (initial.notes.length === 0) return
    let cancelled = false
    async function checkVersion() {
      try {
        const version = await getVersion()
        const state = useAppStore.getState()
        if (
          cancelled ||
          state.notes !== initial.notes ||
          state.currentNoteIndex !== initial.currentNoteIndex
        )
          return
        const lastSeen = localStorage.getItem('papercache-last-seen-version')
        if (lastSeen === version) return
        let index = state.notes.findIndex((n) => n.id === `New Features in v${version}.md`)
        if (index < 0 && lastSeen === null) {
          index = state.notes.findIndex((n) => n.id === 'Welcome.md')
        }
        if (index >= 0) {
          localStorage.setItem('papercache-last-seen-version', version)
          setCurrentNoteIndex(index)
        }
      } catch {
        // The release guide is optional. Keep the user's selected note.
      }
    }
    void checkVersion()
    return () => {
      cancelled = true
    }
  }, [status, setCurrentNoteIndex])

  const containerStyle: React.CSSProperties = {
    fontFamily: fontFamily,
    '--font-family': fontFamily,
    '--note-font-family': noteFontFamily,
    '--heading': fontFamily,
    '--interface-font-scale': interfaceFontSize / 100,
    '--interface-font-weight': interfaceFontWeight,
    '--note-font-scale': noteFontSize / 100,
    '--note-font-weight': noteFontWeight,
  } as React.CSSProperties

  if (bgType === 'color') {
    ;(containerStyle as Record<string, string>)['--bg-color'] = bgColor
    containerStyle.backgroundImage = 'none'
  } else if (bgType === 'image' && bgImage) {
    containerStyle.backgroundImage = `url(${bgImage})`
    containerStyle.backgroundSize = 'cover'
    containerStyle.backgroundPosition = 'center'
    containerStyle.backgroundRepeat = 'no-repeat'
  }

  const handleAppClick = () => {
    setShowMainActionMenu(false)
    editorRef.current?.focus()
  }

  return (
    <div
      className={`app-container ${themePreset} ${showRulings ? 'show-rulings' : ''}`}
      style={containerStyle}
      onClick={handleAppClick}
    >
      {hasNote ? (
        <NoteTitleBar />
      ) : (
        <div className="drag-region" data-tauri-drag-region>
          PaperCache
        </div>
      )}

      {showRemindersView && (
        <RemindersPage
          notes={notes}
          theme={themePreset.includes('dark') ? 'dark' : 'light'}
          onClose={() => setShowRemindersView(false)}
          onNavigateToNote={(noteId) => {
            const idx = notes.findIndex((n) => n.id === noteId)
            if (idx !== -1) {
              setCurrentNoteIndex(idx)
              setShowRemindersView(false)
            }
          }}
          onToggleReminder={(noteId, from, to, insert) => {
            const currentNotes = useAppStore.getState().notes
            const idx = currentNotes.findIndex((n) => n.id === noteId)
            if (idx === -1) return
            const note = currentNotes[idx]!
            const newContent = note.content.slice(0, from) + insert + note.content.slice(to)

            window.electronAPI.saveNote(note.id, newContent)
            if (idx === currentNoteIndex) {
              editorRef.current?.dispatch({ changes: { from, to, insert } })
            }

            setNotes((prevNotes) =>
              prevNotes.map((n) => (n.id === noteId ? { ...n, content: newContent } : n))
            )
          }}
        />
      )}

      <NoteSearch />

      <MainActionMenu />

      {showTimersView && <TimersPage onClose={() => setShowTimersView(false)} />}

      {showGraphView && (
        <Suspense fallback={null}>
          <GraphView
            notes={notes}
            onClose={() => setShowGraphView(false)}
            textColor={textColor}
            bgColor={bgColor}
            accentColor={numColor}
            interfaceFont={fontFamily}
            onNodeClick={(nodeId) => {
              const index = notes.findIndex((n) => n.id === nodeId)
              if (index !== -1) {
                setCurrentNoteIndex(index)
                setShowGraphView(false)
              }
            }}
          />
        </Suspense>
      )}

      {hasNote ? (
        <Editor
          ref={editorRef}
          noteFontFamily={noteFontFamily}
          noteFontSize={noteFontSize}
          noteFontWeight={noteFontWeight}
        />
      ) : (
        <div className="notebook-state">
          {status === 'loading' && <p role="status">Loading notes…</p>}
          {status === 'error' && (
            <>
              <p role="alert">Could not load notes. Check folder access and try again.</p>
              <button type="button" onClick={retry}>
                Retry
              </button>
            </>
          )}
          {status === 'ready' && (
            <>
              <p>No notes yet.</p>
              <button type="button" onClick={() => void createNote()}>
                New note
              </button>
            </>
          )}
        </div>
      )}

      {showSettingsModal && (
        <div
          onClick={(e) => e.stopPropagation()}
          style={{
            position: 'fixed',
            top: 0,
            left: 0,
            right: 0,
            bottom: 0,
            backgroundColor: 'rgba(0, 0, 0, 0.75)',
            backdropFilter: 'blur(5px)',
            zIndex: MODAL_Z_INDEX,
            overflow: 'auto',
          }}
        >
          <Settings onClose={() => setShowSettingsModal(false)} />
        </div>
      )}

      {showKeybindsModal && (
        <div
          onClick={(e) => e.stopPropagation()}
          style={{
            position: 'fixed',
            top: 0,
            left: 0,
            right: 0,
            bottom: 0,
            backgroundColor: 'rgba(0, 0, 0, 0.75)',
            backdropFilter: 'blur(5px)',
            zIndex: KEYBINDS_Z_INDEX,
            overflow: 'auto',
          }}
        >
          <KeybindsModal onClose={() => setShowKeybindsModal(false)} />
        </div>
      )}

      {/* In-app toast notifications */}
      {toasts.length > 0 && (
        <div
          style={{
            position: 'fixed',
            bottom: 24,
            right: 24,
            display: 'flex',
            flexDirection: 'column',
            gap: 8,
            zIndex: TOAST_Z_INDEX,
          }}
        >
          {toasts.map((toast) => (
            <div
              key={toast.id}
              role={toast.type === 'error' ? 'alert' : 'status'}
              onClick={() => {
                if (!toast.actionLabel) removeToast(toast.id)
              }}
              style={{
                padding: '10px 16px',
                borderRadius: 8,
                background:
                  toast.type === 'success'
                    ? 'rgba(16, 185, 129, 0.95)'
                    : toast.type === 'error'
                      ? 'rgba(239, 68, 68, 0.95)'
                      : toast.type === 'warning'
                        ? 'rgba(245, 158, 11, 0.95)'
                        : 'rgba(59, 130, 246, 0.95)',
                color: '#fff',
                fontSize: 13,
                fontFamily: fontFamily,
                boxShadow: '0 4px 12px rgba(0,0,0,0.2)',
                cursor: 'pointer',
                maxWidth: 320,
                animation: 'toast-in 0.25s ease',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: 12,
              }}
            >
              <span>{toast.message}</span>
              {toast.actionLabel && (
                <button
                  onClick={(e) => {
                    e.stopPropagation()
                    toast.onAction?.()
                    removeToast(toast.id)
                  }}
                  style={{
                    background: '#fff',
                    color: '#000',
                    border: 'none',
                    borderRadius: 4,
                    padding: '4px 8px',
                    fontSize: 12,
                    fontWeight: 600,
                    cursor: 'pointer',
                    whiteSpace: 'nowrap',
                  }}
                >
                  {toast.actionLabel}
                </button>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

export default App
