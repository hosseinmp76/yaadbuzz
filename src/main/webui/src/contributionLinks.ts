export type ContributionTarget = 'memory' | 'tribute'

export function readContribution(params: URLSearchParams) {
  const target = params.get('contribute')
  if (target !== 'memory' && target !== 'tribute') return null
  return { target, prompt: (params.get('prompt') ?? '').trim().slice(0, 100) }
}

export function contributionPath(teamId: string, contribution: NonNullable<ReturnType<typeof readContribution>>) {
  const params = new URLSearchParams({
    tab: contribution.target === 'memory' ? 'memories' : 'tributes',
    contribute: contribution.target,
  })
  if (contribution.prompt) params.set('prompt', contribution.prompt)
  return `/teams/${teamId}?${params}`
}

export function contributionInviteUrl(teamId: string, code: string, target: ContributionTarget, prompt: string) {
  const url = new URL('/join', window.location.origin)
  url.searchParams.set('code', code)
  url.searchParams.set('team', teamId)
  url.searchParams.set('contribute', target)
  if (prompt.trim()) url.searchParams.set('prompt', prompt.trim().slice(0, 100))
  return url.toString()
}
