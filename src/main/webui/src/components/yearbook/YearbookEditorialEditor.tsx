import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { api } from '../../api/client'
import { useApiQuery } from '../../api/useApi'
import type { YearbookEditorial, YearbookSection } from '../../api/types'
import { decryptMaybe } from '../../crypto/teamAes'
import { defaultYearbookSections } from './layoutOptions'
import { Button } from '../ui/Button'
import { Input, Label, Select } from '../ui/Field'

type Candidates = { id?: string; title?: string }[]
type ExclusionField = 'excludedMembers' | 'excludedMemories' | 'excludedTopics'
type Chapter = { title: string; memoryIds: string[] }
type Draft = Omit<YearbookEditorial, 'chapters'> & { chapters: Chapter[] }

function move<T>(items: T[], index: number, by: number): T[] {
  const next = [...items]
  const [item] = next.splice(index, 1)
  next.splice(index + by, 0, item)
  return next
}

export function YearbookEditorialEditor({
  teamId, cryptoKey, onSaved, onCancel,
}: {
  teamId: string
  cryptoKey: CryptoKey | null
  onSaved: () => void
  onCancel: () => void
}) {
  const { t } = useTranslation()
  const [{ data, error, fetching }] = useApiQuery(true, () => api.yearbookEditorial(teamId), [teamId])
  const [draft, setDraft] = useState<Draft>()
  const [memoryLabels, setMemoryLabels] = useState<Record<string, string>>({})
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    const editorial = data?.editorial
    if (!editorial) return
    setDraft({
      sections: editorial.sections ?? [...defaultYearbookSections],
      chapters: editorial.chapters?.map(chapter => ({ title: chapter.title ?? '', memoryIds: chapter.memoryIds ?? [] })) ?? [],
      excludedMembers: editorial.excludedMembers ?? [],
      excludedMemories: editorial.excludedMemories ?? [],
      excludedTopics: editorial.excludedTopics ?? [],
    })
    let cancelled = false
    void Promise.all((data.memories ?? []).map(async (memory) => {
      try {
        return [memory.id, await decryptMaybe(cryptoKey, memory.title ?? '')] as const
      } catch {
        return [memory.id, ''] as const
      }
    })).then(values => {
      if (!cancelled) setMemoryLabels(Object.fromEntries(values))
    })
    return () => { cancelled = true }
  }, [data, cryptoKey])

  async function save() {
    if (!draft || saving) return
    setSaving(true)
    try {
      await api.updateYearbookEditorial(teamId, {
        ...draft,
        chapters: draft.chapters.map(chapter => ({ ...chapter, title: chapter.title.trim() })),
      })
      toast.success(t('editorial.saved'))
      onSaved()
    } catch (err) {
      toast.error(err instanceof Error ? err.message : t('common.requestFailed'))
    } finally {
      setSaving(false)
    }
  }

  function setChapter(id: string, chapterIndex: number) {
    setDraft(current => current && ({
      ...current,
      chapters: current.chapters.map((chapter, i) => ({
        ...chapter,
        memoryIds: [
          ...chapter.memoryIds.filter(memoryId => memoryId !== id),
          ...(i === chapterIndex ? [id] : []),
        ],
      })),
    }))
  }

  const groups: { tag: YearbookSection; items: Candidates; exclusions: ExclusionField }[] = [
    { tag: 'MEMBERS', items: data?.members ?? [], exclusions: 'excludedMembers' },
    { tag: 'MEMORIES', items: data?.memories ?? [], exclusions: 'excludedMemories' },
    { tag: 'AWARDS', items: data?.topics ?? [], exclusions: 'excludedTopics' },
  ]

  return (
    <form className="print:hidden mx-auto mb-6 grid w-[min(800px,calc(100%-2rem))] gap-5 rounded-2xl border border-line bg-panel-strong p-5 text-ink"
      onSubmit={(event) => { event.preventDefault(); void save() }}>
      <div>
        <h2 className="font-display text-2xl">{t('editorial.title')}</h2>
        <p className="mt-1 text-sm text-muted">{t('editorial.hint')}</p>
      </div>
      {fetching && <p>{t('team.loading')}</p>}
      {error && <p role="alert">{error.message}</p>}
      {draft && (
        <fieldset disabled={saving} className="grid gap-5">
          <fieldset className="grid gap-2">
            <legend className="font-semibold">{t('editorial.sectionOrder')}</legend>
            {draft.sections.map((section, index) => (
              <div key={section} className="flex flex-wrap items-center gap-2">
                <span className="me-auto">{t(`editorial.sections.${section}`)}</span>
                <Button variant="secondary" disabled={index === 0}
                  aria-label={t('editorial.moveNamedUp', { name: t(`editorial.sections.${section}`) })}
                  onClick={() => setDraft({ ...draft, sections: move(draft.sections, index, -1) })}>
                  ↑
                </Button>
                <Button variant="secondary" disabled={index === draft.sections.length - 1}
                  aria-label={t('editorial.moveNamedDown', { name: t(`editorial.sections.${section}`) })}
                  onClick={() => setDraft({ ...draft, sections: move(draft.sections, index, 1) })}>
                  ↓
                </Button>
              </div>
            ))}
          </fieldset>
          <fieldset className="grid gap-2">
            <legend className="font-semibold">{t('editorial.chapters')}</legend>
            <p className="text-sm text-muted">{t('editorial.chaptersHint')}</p>
            {draft.chapters.map((chapter, index) => (
              <div key={index} className="flex flex-wrap items-end gap-2">
                <Label className="mb-0 min-w-40 flex-1">
                  {t('editorial.chapterTitle', { number: index + 1 })}
                  <Input required maxLength={100} value={chapter.title} onChange={(event) => setDraft({
                    ...draft,
                    chapters: draft.chapters.map((c, i) => i === index ? { ...c, title: event.target.value } : c),
                  })} />
                </Label>
                <Button variant="secondary" disabled={index === 0}
                  aria-label={t('editorial.moveNamedUp', { name: chapter.title || index + 1 })}
                  onClick={() => setDraft({ ...draft, chapters: move(draft.chapters, index, -1) })}>↑</Button>
                <Button variant="secondary" disabled={index === draft.chapters.length - 1}
                  aria-label={t('editorial.moveNamedDown', { name: chapter.title || index + 1 })}
                  onClick={() => setDraft({ ...draft, chapters: move(draft.chapters, index, 1) })}>↓</Button>
                <Button variant="ghost" onClick={() => setDraft({
                  ...draft, chapters: draft.chapters.filter((_, i) => i !== index),
                })}>{t('editorial.removeChapter')}</Button>
              </div>
            ))}
            <Button variant="secondary" className="justify-self-start" disabled={draft.chapters.length >= 50}
              onClick={() => setDraft({ ...draft, chapters: [...draft.chapters, { title: '', memoryIds: [] }] })}>
              {t('editorial.addChapter')}
            </Button>
          </fieldset>
          {groups.map(({ tag, items, exclusions }) => (
            <details key={tag} className="rounded-xl border border-line px-4 py-2">
              <summary className="cursor-pointer font-semibold">{t(`editorial.sections.${tag}`)}</summary>
              <div className="divide-y divide-line">
                {items.map((item, index) => {
                  if (!item.id) return null
                  const id = item.id
                  const label = (tag === 'MEMORIES' ? memoryLabels[id] : item.title)
                    || t('editorial.untitledMemory', { number: index + 1 })
                  const included = !draft[exclusions].includes(id)
                  return (
                    <div key={id} className="flex flex-wrap items-center gap-2 py-2">
                      <label className="flex min-w-0 flex-1 items-center gap-2 wrap-anywhere">
                        <input type="checkbox" checked={included}
                          onChange={() => setDraft({
                            ...draft,
                            [exclusions]: included ? [...draft[exclusions], id] : draft[exclusions].filter(value => value !== id),
                          })} />
                        {label}
                      </label>
                      {tag === 'MEMORIES' && draft.chapters.length > 0 && (
                        <Select className="sm:w-auto" aria-label={t('editorial.chapterFor', { name: label })}
                          value={draft.chapters.findIndex(chapter => chapter.memoryIds.includes(id))}
                          onChange={(event) => setChapter(id, Number(event.target.value))}>
                          <option value={-1}>{t('editorial.ungrouped')}</option>
                          {draft.chapters.map((chapter, i) => (
                            <option key={i} value={i}>{chapter.title || t('editorial.chapterTitle', { number: i + 1 })}</option>
                          ))}
                        </Select>
                      )}
                    </div>
                  )
                })}
              </div>
            </details>
          ))}
        </fieldset>
      )}
      <div className="flex flex-wrap gap-2">
        <Button type="submit" disabled={!draft || saving}>{t('editorial.save')}</Button>
        <Button variant="secondary" disabled={saving} onClick={onCancel}>{t('yearbookLayouts.cancel')}</Button>
      </div>
    </form>
  )
}
