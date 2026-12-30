import { markdown } from '@codemirror/lang-markdown'
import {
  codeFolding,
  ensureSyntaxTree,
  foldEffect,
  foldable,
  foldedRanges,
  unfoldEffect,
} from '@codemirror/language'
import { EditorState } from '@codemirror/state'
import { describe, expect, it } from 'vitest'

const source = [
  '# Main',
  '',
  '\\# Escaped',
  '~~~md',
  '# Fenced heading',
  '~~~',
  '## Child',
  'child text',
  '### Grandchild',
  'grandchild text',
  '## Sibling',
  'sibling text',
  '# Next parent',
  'parent text',
].join('\n')

describe('Markdown heading fold ranges', () => {
  const initial = EditorState.create({ doc: source, extensions: [markdown(), codeFolding()] })
  // A real editor's parse worker advances beyond the first short parse budget.
  // Make this deterministic for a state-only test running alongside other suites.
  if (!ensureSyntaxTree(initial, initial.doc.length, 1000)) throw new Error('Test parse incomplete')
  const state = initial.update({}).state
  function bodyFrom(line: number) {
    const { from, to } = state.doc.line(line)
    const range = foldable(state, from, to)
    return range && state.sliceDoc(range.from, range.to)
  }

  it('includes nested headings but never the next same-level or shallower heading', () => {
    expect(bodyFrom(1)).toBe(
      '\n\n\\# Escaped\n~~~md\n# Fenced heading\n~~~\n## Child\nchild text\n### Grandchild\ngrandchild text\n## Sibling\nsibling text'
    )
    expect(bodyFrom(7)).toBe('\nchild text\n### Grandchild\ngrandchild text')
    expect(bodyFrom(9)).toBe('\ngrandchild text')
    expect(bodyFrom(11)).toBe('\nsibling text')
    expect(bodyFrom(13)).toBe('\nparent text')
  })

  it('does not make fenced or escaped heading-like text into headings', () => {
    expect(bodyFrom(3)).toBeNull()
    expect(bodyFrom(5)).toBeNull()
  })

  it('treats a bare # as a valid heading without putting the next heading in its fold', () => {
    const doc = '#\nText\n# Next'
    const editor = EditorState.create({ doc, extensions: [markdown()] })
    expect(ensureSyntaxTree(editor, doc.length, 1000)).not.toBeNull()
    expect(foldable(editor.update({}).state, 0, 1)).toEqual({ from: 1, to: 6 })
  })

  it('folds and unfolds without rewriting the document or moving a visible cursor', () => {
    const line = state.doc.line(1)
    const positioned = state.update({ selection: { anchor: line.to } }).state
    const range = foldable(positioned, line.from, line.to)!
    const folded = positioned.update({ effects: foldEffect.of(range) }).state
    expect(foldedRanges(folded).size).toBe(1)
    expect(folded.doc.toString()).toBe(source)
    expect(folded.selection.main.head).toBe(line.to)
    const unfolded = folded.update({ effects: unfoldEffect.of(range) }).state
    expect(foldedRanges(unfolded).size).toBe(0)
    expect(unfolded.doc.toString()).toBe(source)
    expect(unfolded.selection.main.head).toBe(line.to)
  })
})
