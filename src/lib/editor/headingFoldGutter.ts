import { foldEffect, foldGutter, foldable, foldedRanges, forceParsing } from '@codemirror/language'
import { EditorSelection } from '@codemirror/state'

// Keep CodeMirror's Markdown-aware fold ranges and the default fold UI. A
// pointer fold must not leave edits targeting text the user can no longer see.
export const headingFoldGutter = foldGutter({
  domEventHandlers: {
    click(view, line) {
      let alreadyFolded = false
      foldedRanges(view.state).between(line.from, line.to, (from) => {
        if (from >= line.from && from <= line.to) alreadyFolded = true
      })
      if (alreadyFolded) return false // Use the built-in unfold action.

      // An initial Markdown tree can end at the viewport. Avoid collapsing a
      // partial section before the parser can find the actual next heading.
      if (!forceParsing(view, view.state.doc.length, 50)) return true
      const fold = foldable(view.state, line.from, line.to)
      if (!fold) return false

      const selection = view.state.selection
      const moveEndpoint = (pos: number) => (pos > fold.from && pos <= fold.to ? fold.from : pos)
      const visible = selection.ranges.map((range) => {
        const anchor = moveEndpoint(range.anchor)
        const head = moveEndpoint(range.head)
        return anchor === range.anchor && head === range.head
          ? range
          : EditorSelection.range(anchor, head)
      })

      view.dispatch({
        selection: EditorSelection.create(visible, selection.mainIndex),
        effects: foldEffect.of(fold),
      })
      return true
    },
  },
})
