import { useEffect, useId, useRef, useState } from 'react'
import type { McpBundleInfo } from '../types'
import { formatMcpSetup, isMcpNodePath, setupMcpLaunch, type McpCopyFormat } from '../lib/mcpSetup'

const formatLabels: Record<McpCopyFormat, string> = {
  agent: 'Copy for my agent',
  json: 'Copy JSON',
  toml: 'Copy Codex TOML',
}

function McpSetupForm({ script, onCancel }: { script: string; onCancel: () => void }) {
  const id = useId()
  const previewRef = useRef<HTMLDetailsElement>(null)
  const textareaRef = useRef<HTMLTextAreaElement>(null)
  const [folder, setFolder] = useState('')
  const [nodePath, setNodePath] = useState('')
  const [format, setFormat] = useState<McpCopyFormat>('agent')
  const [choosing, setChoosing] = useState(false)
  const [folderError, setFolderError] = useState(false)
  const [copying, setCopying] = useState(false)
  const [copyStatus, setCopyStatus] = useState('')
  const preview = setupMcpLaunch(script, folder, nodePath)
  const validNode = isMcpNodePath(script, nodePath)
  const content = preview ? formatMcpSetup(preview, format) : ''
  const windows = /^[A-Za-z]:/.test(script)

  async function chooseFolder() {
    setChoosing(true)
    setFolderError(false)
    setCopyStatus('')
    try {
      const chosen = await window.electronAPI.chooseMcpFolder()
      if (chosen !== null) setFolder(chosen)
    } catch {
      setFolder('')
      setFolderError(true)
    } finally {
      setChoosing(false)
    }
  }

  async function copy() {
    if (!content || choosing || copying) return
    setCopying(true)
    setCopyStatus('')
    try {
      await navigator.clipboard.writeText(content)
      setCopyStatus('Copied to the clipboard.')
    } catch {
      if (previewRef.current) previewRef.current.open = true
      textareaRef.current?.focus()
      textareaRef.current?.select()
      setCopyStatus('Clipboard unavailable. Copy the selected text manually.')
    } finally {
      setCopying(false)
    }
  }

  return (
    <ol className="mcp-steps">
      <li>
        <h4>Choose a folder to share</h4>
        <p>
          Choose your PaperCache vault to share all its Markdown notes, or select a subfolder to
          share fewer. Only choose a local folder you want the agent to read.
        </p>
        <div className="mcp-actions">
          <button type="button" disabled={choosing || copying} onClick={() => void chooseFolder()}>
            {choosing ? 'Choosing…' : folder ? 'Change folder…' : 'Choose folder…'}
          </button>
          {folder && (
            <button
              type="button"
              disabled={choosing || copying}
              onClick={() => {
                setFolder('')
                setFolderError(false)
                setCopyStatus('')
              }}
            >
              Clear selection
            </button>
          )}
        </div>
        {folderError && (
          <p role="alert" className="mcp-error">
            That folder could not be used. Pick a dedicated local folder, not your home folder, a
            drive root or a link. Avoid environment placeholders in its name.
          </p>
        )}
        {folder && (
          <div className="mcp-path">
            <span>Selected folder</span>
            <code>{folder}</code>
          </div>
        )}
      </li>
      <li>
        <h4>Have Node.js 22 or newer on this computer</h4>
        <p>
          PaperCache bundles the server, not Node.js. No extra npm packages or API key are needed.
        </p>
        <details className="mcp-disclosure">
          <summary>What if my client can’t find Node?</summary>
          <div className="setting-group">
            <p id={`${id}-node-help`}>
              Check <code>node --version</code>. Use the full path from{' '}
              <code>{windows ? 'where.exe node' : 'command -v node'}</code>, without added quotes or
              arguments.
            </p>
            <label htmlFor={`${id}-node`}>Node executable path (optional)</label>
            <input
              type="text"
              id={`${id}-node`}
              value={nodePath}
              aria-invalid={!validNode}
              aria-describedby={`${id}-node-help${validNode ? '' : ` ${id}-node-error`}`}
              placeholder={
                windows ? 'C:\\Program Files\\nodejs\\node.exe' : '/opt/homebrew/bin/node'
              }
              autoCapitalize="none"
              autoComplete="off"
              spellCheck={false}
              disabled={copying}
              onChange={(event) => {
                setNodePath(event.target.value)
                setCopyStatus('')
              }}
            />
            {!validNode && (
              <p id={`${id}-node-error`} className="mcp-error">
                Enter a full path ending in {windows ? <code>node.exe</code> : <code>node</code>}.
              </p>
            )}
          </div>
        </details>
      </li>
      <li>
        <h4>Add it to a trusted local client</h4>
        <p>
          Paste the instructions into a trusted agent on this computer, or merge the configuration
          into the client’s local settings. The text contains local paths, not notes or API keys.
        </p>
        <div className="mcp-actions mcp-copy-actions">
          <div className="setting-group">
            <label htmlFor={`${id}-format`}>Setup format</label>
            <select
              id={`${id}-format`}
              value={format}
              disabled={copying}
              onChange={(event) => {
                setFormat(event.target.value as McpCopyFormat)
                setCopyStatus('')
              }}
            >
              <option value="agent">Agent instructions</option>
              <option value="json">JSON · Claude Desktop / compatible</option>
              <option value="toml">TOML · Codex</option>
            </select>
          </div>
          <button
            className="mcp-primary"
            type="button"
            disabled={!content || choosing || copying}
            onClick={() => void copy()}
          >
            {formatLabels[format]}
          </button>
        </div>
        {!folder && <p>Choose a folder to generate the setup text.</p>}
        {folder && !content && validNode && (
          <p role="alert" className="mcp-error">
            Choose a folder with a literal absolute path to continue.
          </p>
        )}
        <p className="mcp-copy-status" role="status">
          {copyStatus}
        </p>
        {content && (
          <details className="mcp-disclosure" ref={previewRef}>
            <summary>Preview setup text</summary>
            <textarea
              aria-label="Generated setup text"
              value={content}
              ref={textareaRef}
              spellCheck={false}
              readOnly
              rows={7}
            />
          </details>
        )}
        <details className="mcp-disclosure">
          <summary>Verify or disconnect</summary>
          <p>
            Restart the client. Look for PaperCache notes in its resources picker. If it only
            supports tools, try <code>list_notes</code> or <code>search_notes</code> to find notes,
            and <code>read_note</code> to open one.
          </p>
          <p>
            To disconnect, disable or remove the server entry in that client and restart it. Closing
            PaperCache or this setup does not disconnect a configured client.
          </p>
        </details>
        <button
          type="button"
          className="mcp-clear"
          disabled={choosing || copying}
          onClick={onCancel}
        >
          Clear setup draft
        </button>
      </li>
    </ol>
  )
}

export function McpSettings() {
  const startRef = useRef<HTMLButtonElement>(null)
  const [bundle, setBundle] = useState<McpBundleInfo | 'error' | null>(null)
  const [showSetup, setShowSetup] = useState(false)

  useEffect(() => {
    let active = true
    window.electronAPI.getMcpBundle().then(
      (info) => {
        if (active) setBundle(info)
      },
      () => {
        if (active) setBundle('error')
      }
    )
    return () => {
      active = false
    }
  }, [])

  return (
    <>
      <div className="settings-section-heading mcp-section-heading">
        <div>
          <h3>Connect a local agent</h3>
          <p>Give a compatible client read-only access to notes you choose.</p>
        </div>
        <span className="mcp-badge">LOCAL STDIO</span>
      </div>
      <div className="mcp-boundary">
        <strong>Nothing connects automatically.</strong>
        <p>
          Only a client you configure starts the server. It can list, search and read eligible
          Markdown notes in the chosen folder and subfolders, but cannot change them. No network
          port is opened. The client’s model provider may receive filenames or note contents.
        </p>
      </div>
      {bundle === null && <p role="status">Checking for the bundled helper…</p>}
      {bundle === 'error' && (
        <p role="alert">The bundled helper could not be checked in this window.</p>
      )}
      {bundle && bundle !== 'error' && bundle.status === 'appImage' && (
        <p>
          An AppImage’s mounted path disappears on exit. For a persistent MCP path, use the Debian
          build or configure your client with the helper from a persistent AppImage extraction.
        </p>
      )}
      {bundle && bundle !== 'error' && bundle.status === 'missing' && (
        <p>The bundled helper was not found. Use an official desktop build that includes MCP.</p>
      )}
      {bundle && bundle !== 'error' && bundle.status === 'unsupportedPath' && (
        <p>The installed helper’s path cannot be used as a literal client setting.</p>
      )}
      {bundle && bundle !== 'error' && bundle.status === 'available' && (
        <>
          <div className="mcp-path">
            <span>Bundled server file found</span>
            <code>{bundle.path}</code>
          </div>
          <p className="mcp-protocol">MCP 2026-07-28 · Also supports earlier stdio clients.</p>
          <button
            className="mcp-primary"
            type="button"
            ref={startRef}
            aria-expanded={showSetup}
            onClick={() => setShowSetup((shown) => !shown)}
          >
            {showSetup ? 'Close setup' : 'Set up MCP'}
          </button>
          {showSetup && (
            <McpSetupForm
              script={bundle.path}
              onCancel={() => {
                setShowSetup(false)
                startRef.current?.focus()
              }}
            />
          )}
        </>
      )}
    </>
  )
}
