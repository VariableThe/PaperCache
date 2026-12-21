export interface ReminderPayload {
  key: string
  label: string
  dueAt: number
}

export interface UpdateStatusPayload {
  status: string
  version?: string
  error?: string
}

export type McpBundleInfo =
  | { status: 'available'; path: string }
  | { status: 'appImage' | 'missing' | 'unsupportedPath' }

export interface ElectronAPI {
  getMcpBundle: () => Promise<McpBundleInfo>
  chooseMcpFolder: () => Promise<string | null>
  closeWindow: () => Promise<void>
  /** Resolves to [] only for an empty notebook; rejects if the notebook cannot be read. */
  getNotes: () => Promise<import('./store/useAppStore').Note[]>
  saveNote: (id: string, content: string) => Promise<boolean>
  deleteNote: (id: string) => Promise<boolean>
  renameNote: (oldId: string, newId: string) => Promise<boolean>
  openAIChat: (args: {
    model: string
    messages: { role: string; content: string }[]
    baseUrl: string
  }) => Promise<{
    choices?: Array<{ message?: { content?: string } }>
    error?: { message?: string }
  }>
  setApiKey: (key: string) => Promise<boolean>
  getApiKeyStatus: () => Promise<boolean>
  checkForUpdates: () => Promise<void>
  restoreWindowState: () => Promise<void>
  isHyprland: () => Promise<boolean>
  readNote: (id: string) => Promise<string>
  exportNote: (filename: string, content: string) => Promise<boolean>
  setDialogOpen: (open: boolean) => Promise<void>
  scheduleReminders: (reminders: ReminderPayload[]) => Promise<void>
  cancelReminders: () => Promise<void>
  scheduleTimer: (id: string, durationMs: number, label: string) => Promise<void>
  cancelTimer: (id: string) => Promise<void>

  removeOnboardingFiles: () => Promise<void>
  quitApp: () => Promise<void>
  openExternal: (url: string) => Promise<void>
  openFile: (path: string) => Promise<void>
  getLaunchAtStartup: () => Promise<boolean>
  setLaunchAtStartup: (value: boolean) => Promise<void>
  updateGlobalShortcut: (action: string, oldShortcut: string, newShortcut: string) => void
  onTriggerNewNote: (callback: () => void) => () => void
  onTriggerTasks: (callback: () => void) => () => void
  safeStorageEncrypt: (val: string) => Promise<string>
  safeStorageDecrypt: (val: string) => Promise<string>
  onPowerSuspend: (callback: () => void) => () => void
  onPowerResume: (callback: () => void) => () => void
  pauseShortcuts: () => Promise<void>
  resumeShortcuts: () => Promise<void>
  onUpdateReady: (callback: () => void) => () => void
  restartApp: () => Promise<void>
  onUpdateStatus: (callback: (payload: UpdateStatusPayload) => void) => () => void
  saveAsset: (dataBase64: string, ext: string, folder: string) => Promise<string>
  readAsset: (assetPath: string) => Promise<string>
}

declare global {
  interface Window {
    electronAPI: ElectronAPI
  }
}
