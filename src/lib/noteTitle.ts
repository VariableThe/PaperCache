// Only new, unnamed notes (which are given a timestamp filename) derive their
// title from their contents. A user-supplied filename is not Markdown.
export const hasAutomaticNoteTitle = (id: string) => /^\d+\.md$/.test(id)

export function getAutomaticNoteTitle(content: string): string {
  const end = content.indexOf('\n')
  const firstLine = (end === -1 ? content : content.slice(0, end)).replace(/\r$/, '')
  const heading = /^ {0,3}#{1,6}(?=[ \t]|$)(.*)$/.exec(firstLine)
  const title = heading ? heading[1]!.replace(/[ \t]+#+[ \t]*$/, '') : firstLine
  return title.trim() || 'New Note'
}
