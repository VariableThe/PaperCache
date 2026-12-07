import { useId } from 'react'
import { FONT_PRESETS, fontStack, isFontPreset } from '../lib/fonts'

interface FontPreferenceProps {
  label: string
  value: string
  onChange: (value: string) => void
}

export function FontPreference({ label, value, onChange }: FontPreferenceProps) {
  const id = useId()
  const custom = !isFontPreset(value)

  return (
    <div className="setting-group">
      <label htmlFor={id}>{label}</label>
      <select
        id={id}
        value={custom ? 'custom' : value}
        onChange={(e) => {
          const next = e.target.value
          onChange(next === 'custom' ? '' : next)
        }}
      >
        {FONT_PRESETS.map(([stack, name]) => (
          <option key={stack} value={stack}>
            {name}
          </option>
        ))}
        <option value="custom">Installed font by name</option>
      </select>
      {custom && (
        <>
          <label htmlFor={`${id}-name`}>{label} name</label>
          <input
            id={`${id}-name`}
            value={value}
            maxLength={160}
            placeholder="e.g. Atkinson Hyperlegible"
            onChange={(e) => onChange(e.target.value)}
            aria-describedby={`${id}-help`}
          />
          <small id={`${id}-help`}>
            Install the font on this device and enter its family name. If unavailable, PaperCache
            uses its default.
          </small>
        </>
      )}
      <p style={{ fontFamily: fontStack(value) }}>Quick notes, clear thoughts.</p>
    </div>
  )
}
