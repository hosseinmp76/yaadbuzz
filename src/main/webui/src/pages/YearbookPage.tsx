import { Printer, ArrowLeft } from '@phosphor-icons/react'
import clsx from 'clsx'
import type { CSSProperties, ReactNode } from 'react'
import { Fragment, useEffect, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { api } from '../api/client'
import type { components, YearbookKeepsake, YearbookLayouts, YearbookSection } from '../api/types'
import { useApiQuery } from '../api/useApi'
import { TeamEncryptionUnlock } from '../components/TeamEncryptionUnlock'
import { Button } from '../components/ui/Button'
import { Avatar } from '../components/ui/Avatar'
import YearbookLayoutControls, { LayoutChoice } from '../components/yearbook/YearbookLayoutControls'
import { MEMORY_LAYOUTS, PROFILE_LAYOUTS, defaultYearbookSections } from '../components/yearbook/layoutOptions'
import { YearbookEditorialEditor } from '../components/yearbook/YearbookEditorialEditor'
import { KeepsakeAppendix } from '../components/yearbook/KeepsakeAppendix'
import { EncryptedImage } from '../crypto/EncryptedImage'
import { decryptKeepsake, decryptYearbookContent } from '../crypto/contentCrypto'
import { useTeamCrypto } from '../crypto/useTeamCrypto'
import { isWrongTeamKeyError } from '../crypto/verifyTeamKey'

type YearbookData = {
  teamId: string
  orgName: string
  teamName: string
  title: string
  subtitle: string
  dedication?: string
  theme: 'CLASSIC' | 'MODERN' | 'SCRAPBOOK' | 'MINIMAL'
  brandColor: string
  logoUrl?: string
  coverMediaUrl?: string
  showMembers: boolean
  showTributes: boolean
  showCharacteristics: boolean
  showMemories: boolean
  showAwards: boolean
  layouts?: YearbookLayouts
  structure?: components['schemas']['Structure']
  members: Array<{
    id: string
    nickname: string
    bio?: string
    avatarUrl?: string
    characteristics: Array<{ title: string; count: number }>
    tributes: Array<{ text: string; writer: string }>
  }>
  memories: Array<{
    id: string
    title?: string
    body: string
    writer: string
    imageUrls?: string[]
    comments?: Array<{ text: string; writer: string; imageUrls?: string[] }>
  }>
  topics: Array<{
    id: string
    title: string
    standings: Array<{ nickname: string; score: number }>
  }>
}

/** Mix a hex color with white for chip backgrounds (print-safe, no color-mix). */
function tint(hex: string, whiteRatio = 0.82): string {
  const raw = hex.replace('#', '')
  if (!/^[0-9a-fA-F]{6}$/.test(raw)) return '#ecfdf5'
  const r = Number.parseInt(raw.slice(0, 2), 16)
  const g = Number.parseInt(raw.slice(2, 4), 16)
  const b = Number.parseInt(raw.slice(4, 6), 16)
  const mix = (c: number) => Math.round(c + (255 - c) * whiteRatio)
  return `#${[mix(r), mix(g), mix(b)].map((c) => c.toString(16).padStart(2, '0')).join('')}`
}

function darken(hex: string, amount = 0.35): string {
  const raw = hex.replace('#', '')
  if (!/^[0-9a-fA-F]{6}$/.test(raw)) return '#134e4a'
  const r = Number.parseInt(raw.slice(0, 2), 16)
  const g = Number.parseInt(raw.slice(2, 4), 16)
  const b = Number.parseInt(raw.slice(4, 6), 16)
  const mix = (c: number) => Math.round(c * (1 - amount))
  return `#${[mix(r), mix(g), mix(b)].map((c) => c.toString(16).padStart(2, '0')).join('')}`
}

export default function YearbookPage() {
  const { teamId = '' } = useParams()
  return <YearbookView key={teamId} teamId={teamId} />
}

function YearbookView({ teamId }: { teamId: string }) {
  const { t } = useTranslation()
  const [searchParams, setSearchParams] = useSearchParams()
  const personal = searchParams.get('copy') === 'personal'
  const editing = !personal && searchParams.get('layouts') === 'edit'
  const [{ data: membership }] = useApiQuery(!personal, () => api.myTeamMembership(teamId), [teamId, personal])
  const isAdmin = membership?.role === 'ADMIN'
  const editorialOpen = !personal && isAdmin && searchParams.get('editorial') === 'edit'
  const [draft, setDraft] = useState<YearbookLayouts>()
  const [saving, setSaving] = useState(false)
  const [{ data: team }] = useApiQuery(!!teamId, () => api.team(teamId), [teamId])
  const {
    ready: cryptoReady, missing: keyMissing, key, keyRejected, unlock, rejectWrongKey,
  } = useTeamCrypto(teamId, team?.encryptionEnabled)
  const [{ data, fetching, error }, reloadYearbook] = useApiQuery(
    !!teamId,
    () => api.yearbook(teamId),
    [teamId],
  )
  const [yearbook, setYearbook] = useState<YearbookData | undefined>()
  const unlocked = !!team && cryptoReady && !keyMissing && (!team.encryptionEnabled || !!key)
  const [{ data: keepsakeData, error: keepsakeError, fetching: loadingKeepsake }, reloadKeepsake] = useApiQuery(
    personal && unlocked, () => api.yearbookKeepsake(teamId), [teamId, personal, unlocked],
  )
  const [keepsake, setKeepsake] = useState<YearbookKeepsake>()
  const [keepsakeReadError, setKeepsakeReadError] = useState(false)

  useEffect(() => {
    if (!personal || !unlocked || !keepsakeData) {
      setKeepsake(undefined)
      return
    }
    let cancelled = false
    setKeepsakeReadError(false)
    void decryptKeepsake(key, keepsakeData).then(book => {
      if (!cancelled) setKeepsake(book)
    }).catch(() => {
      if (cancelled) return
      setKeepsake(undefined)
      setKeepsakeReadError(true)
    })
    return () => { cancelled = true }
  }, [personal, unlocked, keepsakeData, key])

  useEffect(() => {
    let cancelled = false
    void (async () => {
      if (!data || !unlocked) {
        setYearbook(undefined)
        return
      }
      try {
        const decrypted = await decryptYearbookContent(key, data as YearbookData)
        if (!cancelled) setYearbook(decrypted)
      } catch (err) {
        if (isWrongTeamKeyError(err)) {
          await rejectWrongKey()
          if (!cancelled) setYearbook(undefined)
          return
        }
        throw err
      }
    })()
    return () => {
      cancelled = true
    }
  }, [data, unlocked, key, rejectWrongKey])

  const layouts = (editing ? draft : undefined) ?? yearbook?.layouts ?? {}

  function setEditing(edit: boolean) {
    const next = new URLSearchParams(searchParams)
    if (edit) {
      next.delete('editorial')
      next.set('layouts', 'edit')
    } else next.delete('layouts')
    setDraft(undefined)
    setSearchParams(next, { replace: true })
  }

  function showEditorial(open: boolean) {
    const next = new URLSearchParams(searchParams)
    if (open) {
      next.delete('layouts')
      next.set('editorial', 'edit')
    } else next.delete('editorial')
    setDraft(undefined)
    setSearchParams(next, { replace: true })
  }

  function printBook() {
    const pendingImages = Array.from(document.querySelectorAll<HTMLImageElement>('.yearbook-doc img'))
      .some(img => !img.complete)
    if (pendingImages || document.querySelector('.yearbook-doc [aria-busy="true"]')) {
      toast.info(t('keepsake.waitForPhotos'))
      return
    }
    window.print()
  }

  async function saveLayouts() {
    setSaving(true)
    try {
      await api.updateYearbookSettings(teamId, { layouts })
      setYearbook((book) => book && { ...book, layouts })
      setEditing(false)
      toast.success(t('team.designSaved'))
    } catch (err) {
      toast.error(err instanceof Error ? err.message : t('yearbookLayouts.saveFailed'))
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="yearbook-print-root min-h-screen bg-[#faf7f2] text-[#1c1917]">
      <div className="print:hidden mx-auto flex w-[min(1100px,calc(100%-1.25rem))] flex-col gap-3 py-4 sm:w-[min(1100px,calc(100%-2rem))] sm:flex-row sm:items-center sm:justify-between">
        <Link
          to={`/teams/${teamId}?tab=yearbook`}
          className="inline-flex items-center gap-2 text-sm font-semibold text-[#57534e] hover:text-[#1c1917]"
        >
          <ArrowLeft size={18} />
          Back to team
        </Link>
        <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap">
          <Link to={personal ? `/teams/${teamId}/yearbook` : `/teams/${teamId}/yearbook?copy=personal`}
            className="inline-flex min-h-11 items-center justify-center rounded-2xl border border-line bg-panel-strong px-4 font-semibold text-ink">
            {t(personal ? 'keepsake.shared' : 'keepsake.open')}
          </Link>
          {personal && keepsake && (
            <a href="#personal-appendix" className="inline-flex min-h-11 items-center justify-center px-3 font-semibold text-brand">
              {t('keepsake.appendix')}
            </a>
          )}
          {!personal && !editing && (
            <Button variant="secondary" onClick={() => setEditing(true)} disabled={!yearbook}>
              {t('yearbookLayouts.edit')}
            </Button>
          )}
          {isAdmin && !editorialOpen && (
            <Button variant="secondary" onClick={() => showEditorial(true)} disabled={!yearbook}>
              {t('editorial.title')}
            </Button>
          )}
          <Button className="w-full sm:w-auto" onClick={printBook}
            disabled={!unlocked || !yearbook || (personal && (!keepsake || loadingKeepsake || !!keepsakeError))}>
            <Printer size={18} />
            {t('keepsake.print')}
          </Button>
        </div>
      </div>

      {fetching && (
        <p className="mx-auto w-[min(800px,calc(100%-2rem))] text-[#57534e]">Loading yearbook…</p>
      )}
      {error && (
        <p className="mx-auto w-[min(800px,calc(100%-2rem))] text-[#b91c1c]">{error.message}</p>
      )}
      {keyMissing && (
        <div className="mx-auto w-[min(640px,calc(100%-2rem))]">
          <TeamEncryptionUnlock onUnlock={unlock} rejected={keyRejected} />
        </div>
      )}
      {editorialOpen && unlocked && (
        <YearbookEditorialEditor teamId={teamId} cryptoKey={key} onCancel={() => showEditorial(false)}
          onSaved={() => {
            setYearbook(undefined)
            reloadYearbook()
            showEditorial(false)
          }} />
      )}
      {personal && unlocked && (keepsakeError || keepsakeReadError) && (
        <p role="alert" className="mx-auto max-w-2xl p-3 text-danger">
          {keepsakeError?.message ?? t('keepsake.loadFailed')}
        </p>
      )}
      {personal && unlocked && !keepsake && !keepsakeError && !keepsakeReadError && (
        <p className="print:hidden mx-auto max-w-2xl p-3 text-muted">{t('team.loading')}</p>
      )}
      {yearbook && editing && (
        <div className="print:hidden sticky top-0 z-10 mx-auto mb-3 flex w-[min(800px,calc(100%-2rem))] flex-wrap justify-end gap-2 rounded-2xl border border-line bg-panel-strong p-2 shadow-sm">
          <Button variant="ghost" onClick={() => setEditing(false)} disabled={saving}>
            {t('yearbookLayouts.cancel')}
          </Button>
          <Button type="submit" form="yearbook-layouts" disabled={saving}>
            {t('yearbookLayouts.save')}
          </Button>
        </div>
      )}
      {yearbook && editing && (
        <YearbookLayoutControls
          layouts={layouts}
          defaultTitleColor={defaultCoverTitleColor(yearbook.theme)}
          saving={saving}
          onChange={setDraft}
          onSave={() => void saveLayouts()}
        />
      )}
      {unlocked && yearbook && (
        <YearbookDocument
          yearbook={yearbook}
          cryptoKey={key}
          layouts={layouts}
          onLayoutChange={editing ? setDraft : undefined}
          saving={saving}
        >
          {personal && keepsake && (
            <KeepsakeAppendix teamId={teamId} keepsake={keepsake} cryptoKey={key} onChange={reloadKeepsake} />
          )}
        </YearbookDocument>
      )}
    </div>
  )
}

function defaultCoverTitleColor(theme: YearbookData['theme']) {
  return theme === 'SCRAPBOOK' || theme === 'MINIMAL' ? '#1c1917' : '#ffffff'
}

function updateOverride<T extends string>(overrides: Record<string, T> | undefined, id: string, value: T | undefined) {
  const next = { ...overrides }
  if (value === undefined) delete next[id]
  else next[id] = value
  return next
}

function YearbookDocument({
  yearbook,
  cryptoKey,
  layouts,
  onLayoutChange,
  saving,
  children,
}: {
  yearbook: YearbookData
  cryptoKey: CryptoKey | null
  layouts: YearbookLayouts
  onLayoutChange?: (layouts: YearbookLayouts) => void
  saving: boolean
  children?: ReactNode
}) {
  const { t } = useTranslation()
  const theme = yearbook.theme || 'CLASSIC'
  const brand = yearbook.brandColor || '#0F766E'
  const brandDeep = darken(brand)
  const chipBg = tint(brand)
  const branded = theme === 'CLASSIC' || theme === 'MODERN'
  const coverPhoto = yearbook.coverMediaUrl
  const splitCover = layouts.cover === 'SPLIT' && !!(coverPhoto || yearbook.logoUrl)
  const photoLedCover = layouts.cover === 'PHOTO_LED' && !!coverPhoto
  const dedicationOnCover = !layouts.opening || layouts.opening === 'ON_COVER'

  const memoriesById = new Map(yearbook.memories.map(memory => [memory.id, memory]))
  const memoryChapters = (yearbook.structure?.chapters ?? []).map(chapter => ({
    title: chapter.title,
    entries: (chapter.memoryIds ?? []).flatMap(id => {
      const memory = memoriesById.get(id)
      return memory ? [memory] : []
    }),
  })).filter(chapter => chapter.entries.length > 0)
  const assignedMemories = new Set(memoryChapters.flatMap(chapter => chapter.entries.map(memory => memory.id)))
  const ungroupedMemories = yearbook.memories.filter(memory => !assignedMemories.has(memory.id))

  function renderMemory(memory: YearbookData['memories'][number], index: number) {
    const override = layouts.memoryOverrides?.[memory.id]
    const storyFirst = (override ?? layouts.memories) === 'STORY_FIRST'
    const compactComments = layouts.comments === 'COMPACT'
    const photos = memory.imageUrls && memory.imageUrls.length > 0 && (
      <div className={clsx(storyFirst ? 'yearbook-memory-photos grid gap-3' : 'space-y-3')}>
        {memory.imageUrls.map((url, imageIndex) => (
          <EncryptedImage
            key={imageIndex}
            url={url}
            cryptoKey={cryptoKey}
            alt=""
            className="yearbook-block mx-auto h-auto max-h-[32rem] w-auto max-w-full object-contain shadow-md"
          />
        ))}
      </div>
    )
    const story = (
      <div className={clsx('max-w-lg wrap-anywhere', storyFirst ? 'mb-4 text-start' : 'mx-auto mt-4 text-center')}>
        {memory.title && (
          <p className="font-display text-xl font-semibold text-[#1c1917]">{memory.title}</p>
        )}
        <p className="mt-2 whitespace-pre-wrap text-[#1c1917]">{memory.body}</p>
        <p className="mt-2 text-sm italic text-[#57534e]">— {memory.writer}</p>
      </div>
    )
    return (
      <article key={memory.id} className={clsx(!storyFirst && !compactComments && 'yearbook-block')}>
        {onLayoutChange && (
          <div className="print:hidden mb-4 max-w-72 text-start">
            <LayoutChoice
              label={memory.title
                ? t('yearbookLayouts.memoryOverride', { title: memory.title })
                : t('yearbookLayouts.untitledMemoryOverride', { number: index + 1 })}
              options={MEMORY_LAYOUTS}
              value={override ?? layouts.memories}
              disabled={saving}
              onChange={(value) => onLayoutChange({
                ...layouts,
                memoryOverrides: updateOverride(layouts.memoryOverrides, memory.id, value),
              })}
              onReset={override ? () => onLayoutChange({
                ...layouts,
                memoryOverrides: updateOverride(layouts.memoryOverrides, memory.id, undefined),
              }) : undefined}
            />
          </div>
        )}
        {storyFirst ? <>{story}{photos}</> : <>{photos}{story}</>}
        {memory.comments && memory.comments.length > 0 && (
          <div className={clsx(
            'mx-auto mt-6 max-w-md border-t border-[#e7e5e4] pt-4',
            compactComments ? 'space-y-2' : 'space-y-5',
          )}>
            {memory.comments.map((comment, commentIndex) => (
              <div key={commentIndex} className={clsx(
                'yearbook-block wrap-anywhere text-sm',
                compactComments ? 'border-s-2 border-[#e7e5e4] ps-3 text-start' : 'text-center',
              )}>
                {comment.imageUrls && comment.imageUrls.length > 0 && (
                  <div className="mb-2 space-y-2">
                    {comment.imageUrls.map((url, imageIndex) => (
                      <EncryptedImage
                        key={imageIndex}
                        url={url}
                        cryptoKey={cryptoKey}
                        alt=""
                        className={clsx(
                          'h-auto object-contain shadow-sm',
                          compactComments ? 'max-h-24 max-w-full' : 'mx-auto max-h-64 max-w-[85%]',
                        )}
                      />
                    ))}
                  </div>
                )}
                {comment.text && <p className="whitespace-pre-wrap text-[#1c1917]">{comment.text}</p>}
                <p className="mt-0.5 italic text-[#57534e]">— {comment.writer}</p>
              </div>
            ))}
          </div>
        )}
      </article>
    )
  }

  const sections: Record<YearbookSection, ReactNode> = {
    MEMBERS: yearbook.showMembers && (
      <section>
        <SectionHeading color={brand} theme={theme}>
          {t('editorial.sections.MEMBERS')}
        </SectionHeading>
        <div className="mt-5 space-y-12">
          {yearbook.members.map((member) => {
            const override = layouts.profileOverrides?.[member.id]
            const portraitAndText = (override ?? layouts.profiles) === 'PORTRAIT_AND_TEXT'
            return (
              <div
                key={member.id}
                className={clsx(
                  !portraitAndText && 'yearbook-block text-center',
                  theme === 'SCRAPBOOK' && 'rounded-xl border border-[#e7e5e4] bg-[#fffdf8] p-6',
                )}
              >
                {onLayoutChange && (
                  <div className="print:hidden mb-4 max-w-72 text-start">
                    <LayoutChoice
                      label={t('yearbookLayouts.profileOverride', { name: member.nickname })}
                      options={PROFILE_LAYOUTS}
                      value={override ?? layouts.profiles}
                      disabled={saving}
                      onChange={(value) => onLayoutChange({
                        ...layouts,
                        profileOverrides: updateOverride(layouts.profileOverrides, member.id, value),
                      })}
                      onReset={override ? () => onLayoutChange({
                        ...layouts,
                        profileOverrides: updateOverride(layouts.profileOverrides, member.id, undefined),
                      }) : undefined}
                    />
                  </div>
                )}
                <div className={portraitAndText ? 'yearbook-profile--portrait' : 'flex flex-col items-center'}>
                  <Avatar
                    name={member.nickname}
                    src={member.avatarUrl}
                    size="lg"
                    className="!h-auto !w-auto max-h-[160px] max-w-[min(100%,160px)]"
                    style={{ border: `3px solid ${brand}` }}
                  />
                  <div className="min-w-0 wrap-anywhere">
                    <h3 className="mt-4 font-display text-2xl tracking-tight text-[#1c1917]">
                      {member.nickname}
                    </h3>
                    {member.bio && (
                      <p className="mt-1 max-w-md text-[#57534e]">{member.bio}</p>
                    )}
                    {yearbook.showCharacteristics && member.characteristics.length > 0 && (
                      <div className={clsx('mt-3 flex flex-wrap gap-2', !portraitAndText && 'justify-center')}>
                        {member.characteristics.map((c) => (
                          <span
                            key={c.title}
                            className="rounded-md px-2 py-1 text-xs font-semibold"
                            style={{
                              backgroundColor: chipBg,
                              color: brand,
                              border: `1px solid ${brand}`,
                            }}
                          >
                            {c.title} × {c.count}
                          </span>
                        ))}
                      </div>
                    )}
                  </div>
                </div>
                {yearbook.showTributes && (
                  <div className="mx-auto mt-4 max-w-lg space-y-3 text-start">
                    {member.tributes.map((t, idx) => (
                      <blockquote
                        key={`${member.nickname}-${idx}`}
                        className="px-3 py-2"
                        style={{
                          borderInlineStart: `4px solid ${brand}`,
                          backgroundColor: theme === 'MODERN' ? '#f1f5f9' : '#f5f5f4',
                        }}
                      >
                        <p className="whitespace-pre-wrap wrap-anywhere text-[#1c1917]">{t.text}</p>
                        <footer className="mt-1 text-sm text-[#57534e]">— {t.writer}</footer>
                      </blockquote>
                    ))}
                  </div>
                )}
              </div>
            )
          })}
        </div>
      </section>
    ),
    MEMORIES: yearbook.showMemories && (
      <section>
        <SectionHeading color={brand} theme={theme}>
          {t('editorial.sections.MEMORIES')}
        </SectionHeading>
        <div className="mt-5 space-y-14">
          {memoryChapters.map((chapter, index) => (
            <section key={index} className="yearbook-chapter space-y-7">
              <h3 className="font-display text-2xl wrap-anywhere">{chapter.title}</h3>
              {chapter.entries.map(renderMemory)}
            </section>
          ))}
          {ungroupedMemories.map(renderMemory)}
          {yearbook.memories.length === 0 && (
            <p className="text-center text-[#57534e]">No shared memories yet.</p>
          )}
        </div>
      </section>
    ),
    AWARDS: yearbook.showAwards && (
      <section>
        <SectionHeading color={brand} theme={theme}>
          {t('editorial.sections.AWARDS')}
        </SectionHeading>
        <div className="mt-5 space-y-4">
          {yearbook.topics.map((topic) => (
            <article key={topic.id} className="yearbook-block">
              <strong className="text-[#1c1917]">{topic.title}</strong>
              <ul className="mt-2 space-y-1 text-[#57534e]">
                {topic.standings.map((s) => (
                  <li key={s.nickname}>
                    {s.nickname} — {s.score}
                  </li>
                ))}
              </ul>
            </article>
          ))}
          {yearbook.topics.length === 0 && (
            <p className="text-[#57534e]">No award topics yet.</p>
          )}
        </div>
      </section>
    ),
  }

  return (
    <article
      className={clsx(
        'yearbook-doc mx-auto mb-16 w-[min(800px,calc(100%-2rem))] overflow-hidden bg-white shadow-panel print:mb-0 print:w-full print:max-w-none print:shadow-none',
        theme === 'CLASSIC' && 'font-display',
        theme === 'MODERN' && 'font-body',
        theme === 'SCRAPBOOK' && 'font-display',
        theme === 'MINIMAL' && 'font-body',
        `yearbook-theme-${theme}`,
      )}
      style={
        {
          '--yb-brand': brand,
          '--yb-brand-deep': brandDeep,
          color: '#1c1917',
          WebkitPrintColorAdjust: 'exact',
          printColorAdjust: 'exact',
        } as CSSProperties
      }
    >
      <section
        className={clsx(
          'yearbook-cover min-h-[60vh] items-center justify-center px-5 py-12 text-center sm:min-h-[70vh] sm:px-8 sm:py-16 print:min-h-[100vh]',
          splitCover ? 'yearbook-cover--split grid gap-8' : 'flex flex-col',
          photoLedCover && 'yearbook-cover--photo-led',
          branded && 'yearbook-cover--branded',
          theme === 'SCRAPBOOK' && 'yearbook-cover--scrapbook',
          theme === 'MINIMAL' && 'yearbook-cover--minimal',
        )}
        style={
          branded
            ? {
                backgroundColor: brand,
                backgroundImage: `linear-gradient(160deg, ${brand} 0%, ${brandDeep} 70%)`,
                color: '#ffffff',
              }
            : {
                backgroundColor: theme === 'SCRAPBOOK' ? '#faf7f2' : '#ffffff',
                borderColor: brand,
                color: '#1c1917',
              }
        }
      >
        {coverPhoto ? (
          <img
            src={coverPhoto}
            alt=""
            className={clsx(
              'shadow-lg',
              photoLedCover
                ? 'mb-8 aspect-video w-full object-cover'
                : 'max-h-[min(52vh,420px)] w-auto object-contain',
              splitCover && 'mx-auto max-w-full',
              !photoLedCover && !splitCover && 'mb-8 max-w-[min(92%,36rem)]',
            )}
          />
        ) : yearbook.logoUrl ? (
          <img src={yearbook.logoUrl} alt="" className="mx-auto mb-6 max-h-20 max-w-full object-contain" />
        ) : null}
        <div className="min-w-0 max-w-full wrap-anywhere">
          <h1
            className={clsx(
              'font-display text-[clamp(2.4rem,6vw,3.6rem)] leading-tight tracking-[-0.03em] text-current',
              layouts.coverTitleColor && 'yearbook-cover-title--custom',
            )}
            style={{ '--yb-cover-title': layouts.coverTitleColor } as CSSProperties}
          >
            {yearbook.title}
          </h1>
          <p className="mt-3 text-base text-current sm:text-xl">{yearbook.subtitle}</p>
          {dedicationOnCover && yearbook.dedication && (
            <p className={clsx('mt-8 max-w-md text-base italic leading-relaxed text-current', !splitCover && 'mx-auto')}>
              {yearbook.dedication}
            </p>
          )}
          <p className="mt-10 text-sm tracking-[0.2em] uppercase text-current">Yaadbuzz</p>
        </div>
      </section>

      {!dedicationOnCover && yearbook.dedication && (
        <section className="yearbook-opening flex min-h-[50vh] flex-col items-center justify-center gap-6 bg-white px-5 py-12 text-center">
          {layouts.opening === 'PHOTO_AND_TEXT' && coverPhoto && (
            <img src={coverPhoto} alt="" className="max-h-72 max-w-full object-contain" />
          )}
          <p className="max-w-lg whitespace-pre-wrap wrap-anywhere font-display text-2xl leading-relaxed">
            {yearbook.dedication}
          </p>
        </section>
      )}

      <div className="yearbook-body space-y-10 bg-white px-4 py-8 print:px-0 sm:px-10 sm:py-10">
        {(yearbook.structure?.sections ?? defaultYearbookSections).map(section => (
          <Fragment key={section}>{sections[section]}</Fragment>
        ))}
        {children}
      </div>
    </article>
  )
}

function SectionHeading({
  children,
  color,
  theme,
}: {
  children: ReactNode
  color: string
  theme: string
}) {
  return (
    <h2
      className={clsx(
        'border-b-2 pb-2 font-display text-2xl tracking-tight',
        theme === 'MINIMAL' && 'text-sm uppercase tracking-[0.12em]',
      )}
      style={{ color, borderColor: color }}
    >
      {children}
    </h2>
  )
}
