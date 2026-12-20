import {
  useCallback,
  useRef,
  useEffect,
  useLayoutEffect,
  forwardRef,
  useImperativeHandle,
} from 'react'
import CodeMirror from '@uiw/react-codemirror'
import { ViewUpdate } from '@codemirror/view'
import { useAppStore } from '../store/useAppStore'
import { useSettingsStore } from '../store/useSettingsStore'
import { flushNoteSave, scheduleNoteSave } from '../lib/noteAutosave'

import { useEditorExtensions } from '../lib/editor/extensions'
import { MathEvaluator } from '../lib/editor/MathEvaluator'
import { type TransactionSpec } from '@codemirror/state'

import { EditorView } from '@codemirror/view'

export interface EditorRef {
  dispatch: (tx: TransactionSpec) => void
  focus: () => void
  view?: EditorView
}

interface EditorProps {
  noteFontFamily: string
  noteFontSize: number
  noteFontWeight: number
}

export const Editor = forwardRef<EditorRef, EditorProps>(
  ({ noteFontFamily, noteFontSize, noteFontWeight }, ref) => {
    const notes = useAppStore((state) => state.notes)
    const setNotes = useAppStore((state) => state.setNotes)
    const currentNoteIndex = useAppStore((state) => state.currentNoteIndex)
    const activeNote = notes[currentNoteIndex] || { id: '', content: '', mtime: 0 }

    const activeNoteId = activeNote.id
    const themePreset = useSettingsStore((state) => state.themePreset)

    const editorRef = useRef<EditorRef>(null)

    useImperativeHandle(ref, () => ({
      dispatch: (tx: TransactionSpec) => {
        if (editorRef.current?.view) {
          editorRef.current.view.dispatch(tx)
        }
      },
      focus: () => {
        if (editorRef.current?.view) {
          editorRef.current.view.focus()
        }
      },
    }))

    useLayoutEffect(() => {
      editorRef.current?.view?.requestMeasure()
    }, [noteFontFamily, noteFontSize, noteFontWeight])

    const handleEditorChange = useCallback(
      (val: string, viewUpdate?: ViewUpdate) => {
        setNotes((prevNotes) => {
          const updatedNotes = [...prevNotes]
          const noteIndex = updatedNotes.findIndex((note) => note.id === activeNoteId)
          const note = updatedNotes[noteIndex]
          if (note) {
            updatedNotes[noteIndex] = {
              ...note,
              content: val,
            }

            scheduleNoteSave(note.id)
          }
          return updatedNotes
        })

        if (viewUpdate?.transactions?.some((tr) => tr.docChanged)) {
          if (editorRef.current?.view) {
            const view = editorRef.current.view
            MathEvaluator.triggerMathEvaluation(view)
          }
        }
      },
      [activeNoteId, setNotes]
    )

    const extensions = useEditorExtensions()

    useEffect(() => {
      const handleWindowFocus = () => {
        if (editorRef.current?.view && !editorRef.current.view.hasFocus) {
          editorRef.current.view.focus()
        }
      }
      window.addEventListener('focus', handleWindowFocus)
      return () => window.removeEventListener('focus', handleWindowFocus)
    }, [])

    // Flush the note that was active, not whatever now occupies its index.
    useEffect(() => {
      return () => flushNoteSave(activeNoteId)
    }, [activeNoteId])

    useEffect(() => {
      if (editorRef.current?.view) {
        MathEvaluator.triggerMathEvaluation(editorRef.current.view)
      }
    }, [activeNote.id])

    useEffect(() => {
      document.querySelector('.editor-container')?.scrollTo(0, 0)
      document.querySelector('.cm-scroller')?.scrollTo(0, 0)
    }, [activeNote.id])

    return (
      <div className="editor-container">
        <CodeMirror
          key={activeNote.id}
          ref={editorRef}
          value={activeNote.content}
          onChange={handleEditorChange}
          extensions={extensions}
          theme={themePreset === 'grid-dark' || themePreset === 'blueprint' ? 'dark' : 'light'}
          basicSetup={{
            lineNumbers: false,
            foldGutter: false,
            highlightActiveLine: false,
            highlightActiveLineGutter: false,
            highlightSpecialChars: false,
          }}
        />
      </div>
    )
  }
)
