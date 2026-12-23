import { describe, expect, it } from 'vitest'
import { getAutomaticNoteTitle, hasAutomaticNoteTitle } from './noteTitle'

describe('automatic note titles', () => {
  it.each([
    ['# Title\nContent', 'Title'],
    ['  ###  Section ## \r\nContent', 'Section'],
    ['## Release #42', 'Release #42'],
    ['# C#', 'C#'],
    ['# \\#literal', '\\#literal'],
    ['##', 'New Note'],
    ['# ###', 'New Note'],
    ['#hashtag', '#hashtag'],
    ['####### Not a heading', '####### Not a heading'],
    ['\\# Escaped marker', '\\# Escaped marker'],
    ['    # Indented code', '# Indented code'],
    ['~~~md\n# Fenced heading\n~~~', '~~~md'],
    ['', 'New Note'],
    ['\n# Not the first line', 'New Note'],
  ])('derives the first line of %j as %j', (content, title) => {
    expect(getAutomaticNoteTitle(content)).toBe(title)
  })

  it('only auto-names timestamp notes; keeps manual and nested filenames', () => {
    expect(hasAutomaticNoteTitle('1798023851168.md')).toBe(true)
    expect(hasAutomaticNoteTitle('# Important.md')).toBe(false)
    expect(hasAutomaticNoteTitle('Work/1798023851168.md')).toBe(false)
  })
})
