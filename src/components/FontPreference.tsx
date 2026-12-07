import { useId } from 'react'
import {
  FONT_PRESETS,
  FONT_SIZE_MIN,
  FONT_SIZE_MAX,
  FONT_WEIGHT_MIN,
  FONT_WEIGHT_MAX,
  fontStack,
  isFontPreset,
} from '../lib/fonts'

interface FontPreferenceProps {
  label: string
  value: string
  size: number
  weight: number
  onSizeChange: (value: number) => void
  onWeightChange: (value: number) => void
  onChange: (value: string) => void
}

export function FontPreference({
  label,
  value,
  size,
  weight,
  onSizeChange,
  onWeightChange,
  onChange,
}: FontPreferenceProps) {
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
      <label htmlFor={`${id}-size`}>
        {label} size ({size}%)
      </label>
      <input
        id={`${id}-size`}
        type="range"
        min={FONT_SIZE_MIN}
        max={FONT_SIZE_MAX}
        value={size}
        onChange={(e) => onSizeChange(e.target.valueAsNumber)}
      />
      <label htmlFor={`${id}-weight`}>
        {label} weight ({weight})
      </label>
      <input
        id={`${id}-weight`}
        type="range"
        min={FONT_WEIGHT_MIN}
        max={FONT_WEIGHT_MAX}
        step={50}
        value={weight}
        onChange={(e) => onWeightChange(e.target.valueAsNumber)}
      />
      <p
        style={{
          fontFamily: fontStack(value),
          fontSize: `${(16 * size) / 100}px`,
          fontWeight: weight,
        }}
      >
        Quick notes, clear thoughts.
      </p>
    </div>
  )
}
