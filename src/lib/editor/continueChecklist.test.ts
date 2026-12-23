import { markdown } from '@codemirror/lang-markdown'
import { EditorState } from '@codemirror/state'
import { describe, expect, it } from 'vitest'
import { continueChecklist } from './continueChecklist'

const runAtCursor = (input: string) => {
  const anchor = input.indexOf('|')
  let state = EditorState.create({
    doc: input.replace('|', ''),
    selection: { anchor },
    extensions: [markdown()],
  })
  const handled = continueChecklist({
    state,
    dispatch: (transaction) => {
      state = transaction.state
    },
  })
  const cursor = state.selection.main.head
  return {
    handled,
    withCursor: state.doc.sliceString(0, cursor) + '|' + state.doc.sliceString(cursor),
  }
}

describe('checklist Enter command', () => {
  it.each([
    ['- /check Pick up keys|', '- /check Pick up keys\n- /check |'],
    ['- /checked Packed|', '- /checked Packed\n- /check |'],
    ['- Prepare\n  - /check Pack|', '- Prepare\n  - /check Pack\n  - /check |'],
    ['- /check First| second', '- /check First\n- /check |second'],
    ['- /check First| /checked Second', '- /check First\n- |/checked Second'],
    ['- /check |', '|'],
    ['- /check First\n- /check|', '- /check First\n|'],
    ['- Prepare\n  - /check |', '- Prepare\n  |'],
    ['- /check Keep going|\n# Next heading', '- /check Keep going\n- /check |\n# Next heading'],
  ])('continues or exits %j', (input, withCursor) => {
    expect(runAtCursor(input)).toEqual({ handled: true, withCursor })
  })

  it.each([
    '- Regular bullet|',
    '1. Ordered entry|',
    '- /checkpoint|',
    '- /check-this|',
    '- /check| Split before text',
    '- /ch|eck Split marker',
    '    - /check Indented code block|',
    '-     /check Indented code in a list item|',
    '~~~md\n- /check Inside code|fence\n~~~',
    '---\n\\- /check Escaped bullet|',
  ])('leaves regular editor handling alone for %j', (input) => {
    expect(runAtCursor(input)).toEqual({ handled: false, withCursor: input })
  })
})
