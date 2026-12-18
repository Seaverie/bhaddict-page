import { routes, type Operations } from './generated.ts'
import { devLoggingEnabled, recordBackendCall } from './dev-log.ts'
export { backendFailures, devLoggingEnabled } from './dev-log.ts'

export type { Operations, Schemas } from './generated.ts'

type Operation = keyof Operations
type Input<Key extends Operation> = Operations[Key]['input']
type Result<Key extends Operation> = Operations[Key]['result']
type WireInput = {
  path?: Record<string, string | number>
  query?: Record<string, string | number | boolean | null>
  header?: Record<string, string>
  body?: unknown
}

export class ApiError extends Error {
  readonly status: number
  readonly code?: string
  readonly fields: string[]

  constructor(status: number, code?: string, fields: string[] = []) {
    super(`Bhaddict API returned HTTP ${status}`)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.fields = fields
  }
}

export type FormProblem = { status: number; code?: string; fields?: string[] }

export function failed(error?: unknown, fallback: FormProblem = { status: 503 }) {
  const problem = error instanceof ApiError ? { status: error.status, code: error.code, fields: error.fields } : fallback
  return { ok: false as const, ...problem }
}

export { formError } from './form-error.ts'

type ClientOptions = {
  baseUrl: string
  fetcher?: typeof fetch
}

type RequestOptions = {
  signal?: AbortSignal
  headers?: HeadersInit
}

export function createApiClient({ baseUrl, fetcher = fetch }: ClientOptions) {
  return {
    async request<Key extends Operation>(
      operation: Key,
      input: Input<NoInfer<Key>>,
      options: RequestOptions = {},
    ): Promise<Result<Key>> {
      const route = routes[operation]
      const request: WireInput = input
      const path = route.path.replace(/\{([^}]+)\}/g, (_, key: string) => {
        const value = request.path?.[key]
        if (value === undefined) throw new TypeError(`Missing path parameter: ${key}`)
        return encodeURIComponent(value)
      })
      const url = new URL(path, baseUrl)
      for (const [name, value] of Object.entries(request.query ?? {})) {
        if (value !== null && value !== undefined) url.searchParams.set(name, String(value))
      }

      const headers = new Headers(options.headers)
      for (const [name, value] of Object.entries(request.header ?? {})) {
        if (value !== undefined) headers.set(name, value)
      }
      let body: BodyInit | undefined
      if (route.media === 'application/json' && request.body !== undefined) {
        headers.set('Content-Type', route.media)
        body = JSON.stringify(request.body)
      } else if (route.media === 'multipart/form-data' && request.body !== undefined) {
        const form = new FormData()
        for (const [name, value] of Object.entries(request.body as Record<string, Blob | string>)) {
          form.append(name, value)
        }
        headers.delete('Content-Type')
        body = form
      }

      const logging = devLoggingEnabled()
      const start = logging ? performance.now() : 0
      function log(status: number | 'NETWORK_ERROR', responseBody?: unknown) {
        if (logging) recordBackendCall({ method: route.method, path: url.pathname, status,
          duration: performance.now() - start, headers, requestBody: request.body, responseBody })
      }
      let response: Response
      try {
        response = await fetcher(url, {
          method: route.method,
          headers,
          body,
          signal: options.signal,
          cache: 'no-store',
          redirect: 'error',
        })
      } catch (error) {
        log('NETWORK_ERROR')
        throw error
      }
      if (!response.ok) {
        const problem = await response.json().catch(() => null)
        log(response.status, problem)
        const code = typeof problem?.code === 'string' && /^[A-Z0-9_]{1,80}$/.test(problem.code) ? problem.code : undefined
        const fields = Array.isArray(problem?.fieldErrors)
          ? problem.fieldErrors.flatMap((issue: { field?: unknown } | null) =>
            typeof issue?.field === 'string' && /^[a-zA-Z.\d[\]]{1,80}$/.test(issue.field) ? [issue.field] : [])
          : []
        throw new ApiError(response.status, code, fields)
      }
      log(response.status)
      const data: unknown = route.jsonStatuses.includes(response.status) ? await response.json() : undefined
      return { status: response.status, data, headers: response.headers } as Result<Key>
    },
  }
}
