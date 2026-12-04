import { QRCodeCanvas } from 'qrcode.react'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { contributionInviteUrl, type ContributionTarget } from '../../contributionLinks'
import { Button } from '../ui/Button'
import { Input, Label, Select } from '../ui/Field'

export function ContributionQr({ teamId, code }: { teamId: string; code: string }) {
  const { t } = useTranslation()
  const [target, setTarget] = useState<ContributionTarget>('memory')
  const [prompt, setPrompt] = useState('')
  const canvas = useRef<HTMLCanvasElement>(null)
  const link = contributionInviteUrl(teamId, code, target, prompt)

  async function copyLink() {
    try {
      await navigator.clipboard.writeText(link)
      toast.success(t('contribution.copied'))
    } catch {
      toast.error(t('contribution.copyFailed'))
    }
  }

  function download() {
    if (!canvas.current) return
    const anchor = document.createElement('a')
    anchor.href = canvas.current.toDataURL()
    anchor.download = `yaadbuzz-${target}-invite.png`
    anchor.click()
  }

  return (
    <section className="space-y-3 rounded-2xl border border-line p-4">
      <h3 className="font-semibold text-ink">{t('contribution.qrTitle')}</h3>
      <Label>
        {t('contribution.target')}
        <Select value={target} onChange={(event) => setTarget(event.target.value === 'tribute' ? 'tribute' : 'memory')}>
          <option value="memory">{t('team.shareMemory')}</option>
          <option value="tribute">{t('team.writeTribute')}</option>
        </Select>
      </Label>
      <Label>
        {t('contribution.promptLabel')}
        <Input value={prompt} maxLength={100} onChange={(event) => setPrompt(event.target.value)} />
      </Label>
      <QRCodeCanvas ref={canvas} value={link} size={256} marginSize={4} title={t('contribution.qrTitle')}
        className="max-w-full rounded-lg" />
      <Label>
        {t('contribution.link')}
        <Input readOnly value={link} dir="ltr" />
      </Label>
      <div className="flex flex-wrap gap-2">
        <Button variant="secondary" onClick={() => void copyLink()}>{t('contribution.copy')}</Button>
        <Button variant="secondary" onClick={download}>{t('contribution.download')}</Button>
      </div>
    </section>
  )
}
