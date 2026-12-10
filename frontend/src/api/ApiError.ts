interface ProblemDetail {
  type?: string
  title?: string
  status?: number
  detail?: string
  instance?: string
}

const httpMessages: Partial<Record<number, string>> = {
  400: 'The request was invalid.',
  403: 'The request was refused.',
  404: 'The requested resource was not found.',
  409: 'The request conflicts with existing data.',
  502: 'The service is temporarily unavailable.',
}

const technicalDetails = [
  /[<>\r\n]/,
  /\b(?:stack\s*trace|greencharge_user|set-cookie|cookie:|authorization:)/i,
  /\b[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}\b/i,
  /\b(?:[\w$]+\.)+[\w$]*(?:Exception|Error)\b/,
]

function readText(value: unknown): string | undefined {
  return typeof value === 'string' ? value.trim() || undefined : undefined
}

function readMessage(value: unknown): string | undefined {
  const text = readText(value)
  return text && !technicalDetails.some((pattern) => pattern.test(text)) ? text : undefined
}

function readProblem(body: unknown): ProblemDetail | undefined {
  if (typeof body !== 'object' || body === null || Array.isArray(body)) {
    return undefined
  }

  const fields = body as Record<string, unknown>
  const status = fields.status
  return {
    type: readText(fields.type),
    title: readMessage(fields.title),
    status: typeof status === 'number' && Number.isInteger(status) && status >= 100 && status <= 599
      ? status
      : undefined,
    detail: readMessage(fields.detail),
    instance: readText(fields.instance),
  }
}

export class ApiError extends Error {
  readonly status: number
  readonly problem?: ProblemDetail

  constructor(status: number, body?: unknown) {
    const problem = readProblem(body)
    super(problem?.detail ?? problem?.title ?? httpMessages[status] ?? `The request failed (HTTP ${status}).`)
    this.name = 'ApiError'
    this.status = status
    this.problem = problem
  }
}

export class ApiNetworkError extends Error {
  constructor() {
    super('Could not reach the server. Check your connection and try again.')
    this.name = 'ApiNetworkError'
  }
}

export class ApiResponseError extends Error {
  constructor() {
    super('The server returned an unexpected response.')
    this.name = 'ApiResponseError'
  }
}

export function getApiErrorMessage(error: unknown, fallback: string): string {
  return error instanceof ApiError || error instanceof ApiNetworkError || error instanceof ApiResponseError
    ? error.message
    : fallback
}
