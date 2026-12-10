import { ApiError, ApiNetworkError, ApiResponseError } from './ApiError'

type ApiPath = `/api/${string}`

interface ApiRequestOptions {
  method?: 'GET' | 'POST' | 'DELETE'
  headers?: HeadersInit
  signal?: AbortSignal
  json?: unknown
  empty?: boolean
}

function isJson(response: Response): boolean {
  const mediaType = response.headers.get('content-type')?.split(';', 1)[0].trim().toLowerCase()
  return mediaType === 'application/json' || mediaType?.endsWith('+json') === true
}

function rethrowAbort(error: unknown, signal?: AbortSignal): void {
  signal?.throwIfAborted()
  if (error instanceof DOMException && error.name === 'AbortError') {
    throw error
  }
}

async function readProblemBody(response: Response, signal?: AbortSignal): Promise<unknown> {
  if (isJson(response)) {
    try {
      return await response.json()
    } catch (error) {
      rethrowAbort(error, signal)
    }
  }
  return undefined
}

export function apiRequest(path: ApiPath, options: ApiRequestOptions & { empty: true }): Promise<void>
export function apiRequest<T>(path: ApiPath, options?: ApiRequestOptions & { empty?: false }): Promise<T>
export async function apiRequest(path: ApiPath, options: ApiRequestOptions = {}): Promise<unknown> {
  const { method = 'GET', signal, json, empty = false } = options
  const headers = new Headers(options.headers)
  const body = json === undefined ? undefined : JSON.stringify(json)
  if (body !== undefined) {
    headers.set('Content-Type', 'application/json')
  }

  signal?.throwIfAborted()
  let response: Response
  try {
    response = await fetch(path, { method, headers, body, signal, credentials: 'same-origin' })
  } catch (error) {
    rethrowAbort(error, signal)
    throw new ApiNetworkError()
  }

  if (!response.ok) {
    const problem = await readProblemBody(response, signal)
    signal?.throwIfAborted()
    throw new ApiError(response.status, problem)
  }
  if (response.status === 204 && empty) {
    return
  }
  if (response.status === 204 || empty || !isJson(response)) {
    throw new ApiResponseError()
  }

  try {
    return await response.json()
  } catch (error) {
    rethrowAbort(error, signal)
    if (error instanceof SyntaxError) {
      throw new ApiResponseError()
    }
    throw new ApiNetworkError()
  }
}
