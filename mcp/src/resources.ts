import { type McpServer, ProtocolError, ProtocolErrorCode } from '@modelcontextprotocol/server'

import type { openVault } from './vault.js'

const URI_PREFIX = 'papercache://notes/'
const MIME_TYPE = 'text/markdown'
const PAGE_SIZE = 100

function noteUri(id: string): string {
  return URI_PREFIX + id.split('/').map(encodeURIComponent).join('/')
}

function unavailable(): never {
  throw new ProtocolError(ProtocolErrorCode.InvalidParams, 'Note unavailable in this vault.')
}

function noteId(uri: string): string {
  if (!uri.startsWith(URI_PREFIX) || uri.length > URI_PREFIX.length + 4096 * 9) unavailable()
  const id = uri
    .slice(URI_PREFIX.length)
    .split('/')
    .map(decodeURIComponent)
    .join('/')
  if (noteUri(id) !== uri) unavailable()
  return id
}

function cursorOffset(cursor: string | undefined): number {
  if (cursor === undefined) return 0
  const match = /^notes:([1-9][0-9]{0,15})$/.exec(cursor)
  const offset = match ? Number(match[1]) : NaN
  if (!Number.isSafeInteger(offset) || offset % PAGE_SIZE !== 0)
    throw new ProtocolError(ProtocolErrorCode.InvalidParams, 'Invalid note list cursor.')
  return offset
}

export function registerNoteResources(server: McpServer, vault: ReturnType<typeof openVault>) {
  // The high-level template listing callback does not receive the pagination cursor.
  const protocol = server.server
  protocol.registerCapabilities({ resources: {} })
  protocol.setRequestHandler('resources/list', ({ params }) => {
    const offset = cursorOffset(params?.cursor)
    let page: ReturnType<typeof vault.listNotes>
    try {
      page = vault.listNotes('', PAGE_SIZE, offset)
    } catch {
      throw new ProtocolError(ProtocolErrorCode.InternalError, 'The selected vault is unavailable.')
    }
    const { notes, nextOffset } = page
    const resources = notes.map(({ id, bytes }) => ({
      uri: noteUri(id),
      name: id,
      mimeType: MIME_TYPE,
      size: bytes,
    }))
    return nextOffset === null ? { resources } : { resources, nextCursor: `notes:${nextOffset}` }
  })
  protocol.setRequestHandler('resources/templates/list', () => ({ resourceTemplates: [] }))
  protocol.setRequestHandler('resources/read', ({ params: { uri } }) => {
    try {
      const text = vault.readNote(noteId(uri))
      return { contents: [{ uri, mimeType: MIME_TYPE, text }] }
    } catch {
      // Do not echo a requested URI or native filesystem errors.
      unavailable()
    }
  })
}
