import { useAppStore } from '../store/useAppStore'
import { useSettingsStore } from '../store/useSettingsStore'

export function MainActionMenu() {
  const notes = useAppStore((state) => state.notes)
  const currentNoteIndex = useAppStore((state) => state.currentNoteIndex)
  const showMainActionMenu = useAppStore((state) => state.showMainActionMenu)
  const setShowNoteSearch = useAppStore((state) => state.setShowNoteSearch)
  const setShowGraphView = useAppStore((state) => state.setShowGraphView)
  const setShowRemindersView = useAppStore((state) => state.setShowRemindersView)
  const setShowTimersView = useAppStore((state) => state.setShowTimersView)
  const setShowSettingsModal = useAppStore((state) => state.setShowSettingsModal)

  const bgType = useSettingsStore((s) => s.bgType)
  const bgColor = useSettingsStore((s) => s.bgColor)
  const textColor = useSettingsStore((s) => s.textColor)

  if (!showMainActionMenu) return null

  return (
    <div
      style={{
        position: 'absolute',
        bottom: 32,
        left: '50%',
        transform: 'translateX(-50%)',
        display: 'flex',
        justifyContent: 'space-evenly',
        width: 'max(60%, 448px)',
        maxWidth: 'calc(100% - 24px)',
        boxSizing: 'border-box',
        flexWrap: 'wrap',
        rowGap: 8,
        padding: '12px 24px',
        background: bgType === 'color' ? bgColor : 'rgba(255, 255, 255, 0.8)',
        border: '1px solid rgba(128, 128, 128, 0.2)',
        borderRadius: 8,
        boxShadow: '0 4px 12px rgba(0,0,0,0.1)',
        zIndex: 100,
      }}
    >
      <button
        onClick={() => setShowSettingsModal(true)}
        style={{
          background: 'transparent',
          border: 'none',
          color: textColor,
          cursor: 'pointer',
          fontSize: 14,
        }}
      >
        Settings
      </button>
      <button
        onClick={() => setShowNoteSearch(true)}
        style={{
          background: 'transparent',
          border: 'none',
          color: textColor,
          cursor: 'pointer',
          fontSize: 14,
        }}
      >
        Search
      </button>
      <button
        onClick={() => setShowGraphView(true)}
        style={{
          background: 'transparent',
          border: 'none',
          color: textColor,
          cursor: 'pointer',
          fontSize: 14,
        }}
      >
        Graph View
      </button>
      <button
        onClick={() => setShowRemindersView(true)}
        style={{
          background: 'transparent',
          border: 'none',
          color: textColor,
          cursor: 'pointer',
          fontSize: 14,
        }}
      >
        Tasks
      </button>
      <button
        onClick={() => setShowTimersView(true)}
        style={{
          background: 'transparent',
          border: 'none',
          color: textColor,
          cursor: 'pointer',
          fontSize: 14,
        }}
      >
        Timers
      </button>
      <button
        onClick={() => {
          const note = notes[currentNoteIndex]
          if (note) {
            const filename = note.id.split('/').pop() || 'note.md'
            window.electronAPI.exportNote(filename, note.content)
          }
        }}
        style={{
          background: 'transparent',
          border: 'none',
          color: textColor,
          cursor: 'pointer',
          fontSize: 14,
        }}
      >
        Export
      </button>
    </div>
  )
}
