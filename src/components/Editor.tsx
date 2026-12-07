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

import { useEditorExtensions } from '../lib/editor/extensions'
import { MathEvaluator } from '../lib/editor/MathEvaluator'
import { type TransactionSpec } from '@codemirror/state'
const SAVE_DEBOUNCE_MS = 500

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

    const saveTimeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null)

    const handleEditorChange = useCallback(
      (val: string, viewUpdate?: ViewUpdate) => {
        setNotes((prevNotes) => {
          const updatedNotes = [...prevNotes]
          if (updatedNotes[currentNoteIndex]) {
            const note = updatedNotes[currentNoteIndex]
            updatedNotes[currentNoteIndex] = {
              ...note,
              content: val,
            }

            if (saveTimeoutRef.current) clearTimeout(saveTimeoutRef.current)
            saveTimeoutRef.current = setTimeout(() => {
              window.electronAPI.saveNote(note.id, val)
            }, SAVE_DEBOUNCE_MS)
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
      [currentNoteIndex, setNotes]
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

    useEffect(() => {
      return () => {
        if (saveTimeoutRef.current) clearTimeout(saveTimeoutRef.current)
      }
    }, [currentNoteIndex])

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
