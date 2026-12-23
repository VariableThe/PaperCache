import { syntaxTree } from '@codemirror/language'
import type { StateCommand } from '@codemirror/state'

const checklistPrefix = /^([ \t]*)([-+*][ \t]+)\/check(?:ed)?(?=[ \t]|$)[ \t]*/
const checklistMarker = /^\/check(?:ed)?(?=[ \t]|$)/

export const continueChecklist: StateCommand = ({ state, dispatch }) => {
  const { main, ranges } = state.selection
  if (state.readOnly || ranges.length !== 1 || !main.empty) return false
  const line = state.doc.lineAt(main.head)
  const match = checklistPrefix.exec(line.text)
  if (!match) return false

  const [prefix] = match
  const indent = match[1]!
  const bullet = match[2]!
  const itemStart = line.from + indent.length
  let node = syntaxTree(state).resolveInner(itemStart + bullet.length + 1, -1)
  while (node.parent && node.name !== 'ListItem') {
    if (node.name === 'CodeBlock' || node.name === 'FencedCode') return false
    node = node.parent
  }
  // Only continue the list item whose own bullet is on this line.
  if (node.name !== 'ListItem' || node.from !== itemStart) return false

  const offset = main.head - line.from
  if (offset < prefix.trimEnd().length) return false
  if (prefix.length === line.text.length) {
    dispatch(
      state.update({
        changes: { from: itemStart, to: line.to },
        selection: { anchor: itemStart },
        userEvent: 'input',
        scrollIntoView: true,
      })
    )
    return true
  }
  // Leave Enter before the item text to the ordinary Markdown list binding.
  if (offset < prefix.length) return false

  const remaining = line.text.slice(offset)
  const leadingSpaces = /^[ \t]*/.exec(remaining)![0].length
  const continuedPrefix = checklistMarker.test(remaining.slice(leadingSpaces)) ? '' : '/check '
  const insert = state.lineBreak + indent + bullet + continuedPrefix
  dispatch(
    state.update({
      changes: { from: main.head, to: main.head + leadingSpaces, insert },
      // A document line break counts as one position, even with CRLF storage.
      selection: { anchor: main.head + 1 + indent.length + bullet.length + continuedPrefix.length },
      userEvent: 'input',
      scrollIntoView: true,
    })
  )
  return true
}
