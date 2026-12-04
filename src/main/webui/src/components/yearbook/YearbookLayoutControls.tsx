import { useTranslation } from 'react-i18next'
import type { YearbookLayouts } from '../../api/types'
import { Button } from '../ui/Button'
import { Label, Select } from '../ui/Field'
import { MEMORY_LAYOUTS, PROFILE_LAYOUTS } from './layoutOptions'

export function LayoutChoice<T extends string>({
  label,
  options,
  value,
  disabled,
  onChange,
  onReset,
}: {
  label: string
  options: readonly [T, ...T[]]
  value: T | undefined
  disabled?: boolean
  onChange: (value: T) => void
  onReset?: () => void
}) {
  const { t } = useTranslation()
  return (
    <>
      <Label className="mb-0">
        {label}
        <Select
          value={value ?? options[0]}
          disabled={disabled}
          onChange={(event) => {
            const selected = options.find((option) => option === event.target.value)
            if (selected !== undefined) onChange(selected)
          }}
        >
          {options.map((option) => <option key={option} value={option}>{t('yearbookLayouts.choices.' + option)}</option>)}
        </Select>
      </Label>
      {onReset && (
        <Button variant="ghost" disabled={disabled} onClick={onReset}>
          {t('yearbookLayouts.matchSection')}
        </Button>
      )}
    </>
  )
}

export default function YearbookLayoutControls({
  layouts,
  defaultTitleColor,
  saving,
  onChange,
  onSave,
}: {
  layouts: YearbookLayouts
  defaultTitleColor: string
  saving: boolean
  onChange: (layouts: YearbookLayouts) => void
  onSave: () => void
}) {
  const { t } = useTranslation()
  return (
    <form
      id="yearbook-layouts"
      className="print:hidden mx-auto w-[min(800px,calc(100%-2rem))] mb-6 rounded-2xl border border-line bg-panel-strong p-5"
      onSubmit={(event) => { event.preventDefault(); onSave() }}
    >
      <h2 className="font-display text-xl text-ink">{t('yearbookLayouts.edit')}</h2>
      <p className="mt-1 text-sm text-muted">{t('yearbookLayouts.previewHint')}</p>
      <fieldset disabled={saving} className="mt-4 grid gap-4 sm:grid-cols-2">
        <LayoutChoice label={t('yearbookLayouts.cover')} options={['CENTERED', 'PHOTO_LED', 'SPLIT']}
          value={layouts.cover} onChange={(cover) => onChange({ ...layouts, cover })} />
        <LayoutChoice label={t('yearbookLayouts.opening')} options={['ON_COVER', 'DEDICATION', 'PHOTO_AND_TEXT']}
          value={layouts.opening} onChange={(opening) => onChange({ ...layouts, opening })} />
        <LayoutChoice label={t('yearbookLayouts.profiles')} options={PROFILE_LAYOUTS}
          value={layouts.profiles} onChange={(profiles) => onChange({ ...layouts, profiles })} />
        <LayoutChoice label={t('yearbookLayouts.memories')} options={MEMORY_LAYOUTS}
          value={layouts.memories} onChange={(memories) => onChange({ ...layouts, memories })} />
        <LayoutChoice label={t('yearbookLayouts.comments')} options={['SPACIOUS', 'COMPACT']}
          value={layouts.comments} onChange={(comments) => onChange({ ...layouts, comments })} />
        <div className="flex flex-wrap items-end gap-2">
          <Label className="mb-0">
            {t('yearbookLayouts.coverTitleColor')}
            <input
              type="color"
              className="h-11 w-14 cursor-pointer rounded-xl border border-line bg-panel-strong p-1"
              value={layouts.coverTitleColor ?? defaultTitleColor}
              onChange={(event) => onChange({ ...layouts, coverTitleColor: event.target.value })}
            />
          </Label>
          {layouts.coverTitleColor && (
            <Button variant="ghost" onClick={() => onChange({ ...layouts, coverTitleColor: undefined })}>
              {t('yearbookLayouts.useThemeColor')}
            </Button>
          )}
        </div>
      </fieldset>
    </form>
  )
}
