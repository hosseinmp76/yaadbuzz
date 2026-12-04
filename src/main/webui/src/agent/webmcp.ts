import { useEffect } from 'react'
import { api } from '../api/client'
import { ApiError } from '../api/authHeaders'
import { useAuth } from '../auth'
import { getStoredUserId } from '../authStorage'

type ToolResult = Record<string, unknown>
type Tool = {
  name: string
  description: string
  inputSchema: {
    type: 'object'
    properties: Record<string, unknown>
    required?: string[]
    additionalProperties: false
  }
  annotations: { readOnlyHint: true; untrustedContentHint?: true }
  execute: (args: Record<string, unknown>, options?: { signal?: AbortSignal }) => ToolResult | Promise<ToolResult>
}

type ModelContext = {
  registerTool: (tool: Tool, options?: { signal: AbortSignal }) => void | Promise<void>
  unregisterTool?: (name: string) => void
}

const emptyInput = { type: 'object', properties: {}, additionalProperties: false } as const
const readOnly = { readOnlyHint: true } as const
const untrustedRead = { readOnlyHint: true, untrustedContentHint: true } as const
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

const publicTools: Tool[] = [
  {
    name: 'yaadbuzz_site_info',
    description: 'Find Yaadbuzz documentation, OpenAPI, authentication instructions, and public site links.',
    inputSchema: emptyInput,
    annotations: readOnly,
    execute: () => ({
      name: 'Yaadbuzz',
      summary: 'Collaborative yearbooks with memories, tributes, awards, and printable keepsakes.',
      license: 'AGPL-3.0-only',
      urls: {
        home: '/',
        source: '/source',
        guide: '/agent-guide.md',
        authentication: '/auth.md',
        apiCatalog: '/.well-known/api-catalog',
        openapi: '/q/openapi?format=json',
      },
    }),
  },
  {
    name: 'yaadbuzz_public_pages',
    description: 'List public Yaadbuzz pages and documentation.',
    inputSchema: emptyInput,
    annotations: readOnly,
    execute: () => ({
      pages: ['/', '/about', '/features', '/alternatives', '/source', '/agent-guide.md', '/auth.md'],
    }),
  },
]

function sessionError(userId: string, signal?: AbortSignal): ToolResult | undefined {
  if (signal?.aborted) return { error: 'cancelled' }
  if (getStoredUserId() !== userId) return { error: 'session_changed', message: 'Sign in and try again.' }
}

async function readInSession(userId: string, signal: AbortSignal | undefined, load: () => Promise<ToolResult>) {
  const before = sessionError(userId, signal)
  if (before) return before
  try {
    const result = await load()
    return sessionError(userId, signal) ?? result
  } catch (error) {
    const invalidSession = sessionError(userId, signal)
    if (invalidSession) return invalidSession
    if (error instanceof ApiError && [401, 403, 404].includes(error.status)) {
      return { error: 'unavailable', status: error.status, message: 'Check your sign-in and team access.' }
    }
    return { error: 'request_failed', message: 'Yaadbuzz could not complete this read.' }
  }
}

function accountTools(userId: string): Tool[] {
  return [
    {
      name: 'yaadbuzz_my_teams',
      description: 'List teams available to the signed-in member. Use the returned team IDs to look up a shared yearbook outline.',
      inputSchema: emptyInput,
      annotations: untrustedRead,
      execute: (_, options) => readInSession(userId, options?.signal, async () => ({
        teams: (await api.myTeams({ signal: options?.signal, navigateOnAuthError: false })).map(({ id, name, encryptionEnabled }) => ({
          id, name, encryptionEnabled: !!encryptionEnabled, yearbookPath: `/teams/${id}/yearbook`,
        })),
      })),
    },
    {
      name: 'yaadbuzz_team_yearbook_outline',
      description: 'Read the title, visible section order, item counts, and memory chapters for a shared yearbook. Requires team membership.',
      inputSchema: {
        type: 'object',
        properties: { teamId: { type: 'string', description: 'Team ID from yaadbuzz_my_teams.' } },
        required: ['teamId'],
        additionalProperties: false,
      },
      annotations: untrustedRead,
      execute: (args, options) => {
        const teamId = args?.teamId
        if (typeof teamId !== 'string' || !uuid.test(teamId)) {
          return { error: 'invalid_input', message: 'Pass a team ID returned by yaadbuzz_my_teams.' }
        }
        return readInSession(userId, options?.signal, async () => ({
          ...await api.yearbookOutline(teamId, options?.signal),
          yearbookPath: `/teams/${teamId}/yearbook`,
        }))
      },
    },
  ]
}

function registerTools(tools: Tool[]) {
  // WebMCP moved from navigator to document. Both are optional on regular browsers.
  const primary = (document as Document & { modelContext?: ModelContext }).modelContext
  const context = primary ?? (navigator as Navigator & { modelContext?: ModelContext }).modelContext
  if (!context?.registerTool) return

  const registration = new AbortController()
  for (const tool of tools) {
    const execute: Tool['execute'] = (args, options) => {
      const signal = options?.signal
        ? AbortSignal.any([options.signal, registration.signal])
        : registration.signal
      if (signal.aborted) return { error: 'cancelled' }
      return tool.execute(args, { signal })
    }
    void (async () => {
      try {
        await context.registerTool({ ...tool, execute }, { signal: registration.signal })
      } catch (error) {
        if (!registration.signal.aborted) console.warn('WebMCP tool registration failed', tool.name, error)
      }
    })()
  }

  return () => {
    registration.abort()
    // Older previews used explicit removal instead of AbortSignal.
    for (const tool of tools) context.unregisterTool?.(tool.name)
  }
}

export function useWebMcpTools() {
  const { user, accessToken } = useAuth()
  const userId = accessToken ? user?.userId : undefined
  useEffect(() => registerTools(publicTools), [])
  useEffect(() => userId ? registerTools(accountTools(userId)) : undefined, [userId])
}
