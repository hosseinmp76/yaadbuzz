import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { api } from '../../api/client'
import type { KeepsakePage, YearbookKeepsake } from '../../api/types'
import { EncryptedImage } from '../../crypto/EncryptedImage'
import { decryptBinary, encryptBinary, encryptMaybe } from '../../crypto/teamAes'
import { Avatar } from '../ui/Avatar'
import { Button } from '../ui/Button'
import { Input, Label, Textarea } from '../ui/Field'

const imageTypes = ['image/jpeg', 'image/png', 'image/webp', 'image/gif']
const maxPhotoBytes = 5 * 1024 * 1024

function PrivatePhoto({ teamId, id, cryptoKey }: { teamId: string; id: string; cryptoKey: CryptoKey | null }) {
  const { t } = useTranslation()
  const [src, setSrc] = useState<string>()
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    let objectUrl: string | undefined
    setSrc(undefined)
    setFailed(false)
    void (async () => {
      try {
        let blob = await api.keepsakePhoto(teamId, id, controller.signal)
        if (blob.type === 'application/octet-stream' && cryptoKey) {
          const { bytes, mimeType } = await decryptBinary(cryptoKey, await blob.arrayBuffer())
          blob = new Blob([bytes], { type: mimeType })
        }
        if (!imageTypes.includes(blob.type)) throw new Error('Unexpected image format')
        if (!controller.signal.aborted) {
          objectUrl = URL.createObjectURL(blob)
          setSrc(objectUrl)
        }
      } catch {
        if (!controller.signal.aborted) setFailed(true)
      }
    })()
    return () => {
      controller.abort()
      if (objectUrl) URL.revokeObjectURL(objectUrl)
    }
  }, [teamId, id, cryptoKey])

  if (failed) return <p className="text-sm text-danger">{t('keepsake.photoFailed')}</p>
  if (!src) return <p aria-busy="true" className="print:hidden text-sm text-muted">{t('team.loading')}</p>
  return <img src={src} alt="" className="yearbook-block mx-auto max-h-[30rem] max-w-full object-contain" />
}

function PageForm({
  teamId, page, cryptoKey, onSaved, onCancel,
}: {
  teamId: string
  page?: KeepsakePage
  cryptoKey: CryptoKey | null
  onSaved: (pageId: string) => void
  onCancel: () => void
}) {
  const { t } = useTranslation()
  const [title, setTitle] = useState(page?.title ?? '')
  const [body, setBody] = useState(page?.body ?? '')
  const [file, setFile] = useState<File>()
  const [removePhoto, setRemovePhoto] = useState(false)
  const [saving, setSaving] = useState(false)
  const formRef = useRef<HTMLFormElement>(null)
  useEffect(() => { formRef.current?.scrollIntoView({ block: 'nearest' }) }, [])
  const empty = !title.trim() && !body.trim() && !file && (!page?.hasPhoto || removePhoto)

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (saving || empty) return
    setSaving(true)
    try {
      const form = new FormData()
      form.set('title', title.trim() ? await encryptMaybe(cryptoKey, title.trim()) : '')
      form.set('body', body.trim() ? await encryptMaybe(cryptoKey, body.trim()) : '')
      if (page) form.set('removePhoto', String(removePhoto))
      if (file) {
        if (!imageTypes.includes(file.type) || file.size > maxPhotoBytes) throw new Error(t('keepsake.photoLimit'))
        const photo = cryptoKey ? await encryptBinary(cryptoKey, await file.arrayBuffer(), file.type) : file
        if (photo.size > maxPhotoBytes) throw new Error(t('keepsake.photoLimit'))
        form.set('photo', photo, file.name)
      }
      const saved = await api.saveKeepsakePage(teamId, form, page?.id)
      onSaved(saved.id)
    } catch (err) {
      toast.error(err instanceof Error ? err.message : t('common.requestFailed'))
    } finally {
      setSaving(false)
    }
  }

  return (
    <form ref={formRef} className="print:hidden space-y-3 rounded-xl border border-line p-4" onSubmit={save}>
      <h3 className="font-semibold">{t(page ? 'keepsake.edit' : 'keepsake.add')}</h3>
      <fieldset disabled={saving}>
        <Label>
          {t('keepsake.pageTitle')}
          <Input value={title} maxLength={120} onChange={event => setTitle(event.target.value)} />
        </Label>
        <Label>
          {t('keepsake.pageText')}
          <Textarea value={body} rows={5} maxLength={4000} onChange={event => setBody(event.target.value)} />
        </Label>
        <Label>
          {t('keepsake.photo')}
          <Input type="file" accept={imageTypes.join(',')} onChange={event => setFile(event.target.files?.[0])} />
        </Label>
        {page?.hasPhoto && !file && (
          <label className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={removePhoto} onChange={event => setRemovePhoto(event.target.checked)} />
            {t('keepsake.removePhoto')}
          </label>
        )}
      </fieldset>
      <div className="flex flex-wrap gap-2">
        <Button type="submit" disabled={saving || empty}>
          {t('keepsake.save')}
        </Button>
        <Button variant="secondary" disabled={saving} onClick={onCancel}>{t('yearbookLayouts.cancel')}</Button>
      </div>
    </form>
  )
}

export function KeepsakeAppendix({
  teamId, keepsake, cryptoKey, onChange,
}: {
  teamId: string
  keepsake: YearbookKeepsake
  cryptoKey: CryptoKey | null
  onChange: () => void
}) {
  const { t } = useTranslation()
  const [editing, setEditing] = useState<KeepsakePage | 'new'>()
  const [photoRevisions, setPhotoRevisions] = useState<Record<string, number>>({})
  const [deleting, setDeleting] = useState<string>()

  async function remove(page: KeepsakePage) {
    if (deleting || !window.confirm(t('keepsake.confirmDelete'))) return
    setDeleting(page.id)
    try {
      await api.deleteKeepsakePage(teamId, page.id)
      onChange()
    } catch (err) {
      toast.error(err instanceof Error ? err.message : t('common.requestFailed'))
    } finally {
      setDeleting(undefined)
    }
  }

  return (
    <section id="personal-appendix" className="yearbook-appendix space-y-8 border-t border-line pt-6">
      <div className="space-y-3">
        <h2 className="font-display text-2xl">{t('keepsake.appendix')}</h2>
        <p className="print:hidden text-sm text-muted">{t('keepsake.privateHint')}</p>
        <div className="flex items-center gap-4">
          <Avatar name={keepsake.nickname} src={keepsake.avatarUrl} size="md" />
          <div className="min-w-0 wrap-anywhere">
            <h3 className="font-display text-xl">{keepsake.nickname}</h3>
            {keepsake.bio && <p className="whitespace-pre-wrap">{keepsake.bio}</p>}
          </div>
        </div>
      </div>
      {keepsake.tributes.length > 0 && (
        <section className="space-y-3">
          <h3 className="font-display text-xl">{t('keepsake.received')}</h3>
          {keepsake.tributes.map((tribute, index) => (
            <blockquote key={index} className="rounded-lg border-s-2 border-line ps-4">
              <p className="whitespace-pre-wrap wrap-anywhere">{tribute.text}</p>
              {tribute.imageUrls?.map((url, imageIndex) =>
                <EncryptedImage key={imageIndex} url={url} cryptoKey={cryptoKey}
                  className="my-3 max-h-[24rem] max-w-full object-contain" />,
              )}
              <footer className="text-sm text-[#57534e]">— {tribute.writer}</footer>
            </blockquote>
          ))}
        </section>
      )}
      <section className="space-y-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h3 className="font-display text-xl">{t('keepsake.pages')}</h3>
          {!editing && <Button className="print:hidden" variant="secondary" onClick={() => setEditing('new')}>{t('keepsake.add')}</Button>}
        </div>
        {keepsake.pages.map(page => (
          <article key={page.id} className="space-y-3 rounded-xl border border-line p-4">
            {page.title && <h4 className="font-display text-lg wrap-anywhere">{page.title}</h4>}
            {page.body && <p className="whitespace-pre-wrap wrap-anywhere">{page.body}</p>}
            {page.hasPhoto && <PrivatePhoto key={photoRevisions[page.id] ?? 0} teamId={teamId} id={page.id} cryptoKey={cryptoKey} />}
            {(editing === 'new' || editing?.id !== page.id) && (
              <div className="print:hidden flex flex-wrap gap-2">
                <Button variant="secondary" disabled={!!editing || !!deleting} onClick={() => setEditing(page)}>
                  {t('keepsake.edit')}
                </Button>
                <Button variant="ghost" disabled={!!editing || !!deleting} onClick={() => void remove(page)}>
                  {t('keepsake.delete')}
                </Button>
              </div>
            )}
          </article>
        ))}
        {editing && (
          <PageForm key={editing === 'new' ? 'new' : editing.id} teamId={teamId}
            page={editing === 'new' ? undefined : editing} cryptoKey={cryptoKey}
            onCancel={() => setEditing(undefined)}
            onSaved={(pageId) => {
              setPhotoRevisions(current => ({ ...current, [pageId]: (current[pageId] ?? 0) + 1 }))
              setEditing(undefined)
              onChange()
            }} />
        )}
      </section>
    </section>
  )
}
