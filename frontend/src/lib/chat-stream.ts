import { resolveApiUrl } from './api'
import type { CandidateProfile, ChatMessage, ChatStructuredPayload } from './types'
import type { ChatScene } from './api'
import { readAuthSession } from './auth'

export type ChatStreamEvent =
  | {
      readonly type: 'start'
      readonly userMessage: ChatMessage
      readonly assistantMessage: ChatMessage
      readonly sessionId: string
      readonly structuredPayload?: ChatStructuredPayload
    }
  | {
      readonly type: 'chunk'
      readonly assistantMessageId: string
      readonly index: number
      readonly content: string
    }
  | {
      readonly type: 'complete'
      readonly sessionId: string
      readonly assistantMessage: ChatMessage
      readonly structuredPayload?: ChatStructuredPayload
    }
  | {
      readonly type: 'error'
      readonly sessionId: string
      readonly assistantMessage: ChatMessage
      readonly message: string
      readonly code: string
      readonly retryable: boolean
      readonly statusCode: number
      readonly structuredPayload?: ChatStructuredPayload
    }

interface StreamErrorResponse {
  readonly success: boolean
  readonly data?: null
  readonly error?: string | null
  readonly meta?: unknown
}

function isStreamErrorResponse(value: unknown): value is StreamErrorResponse {
  if (typeof value !== 'object' || value === null) {
    return false
  }

  const candidate = value as Record<string, unknown>
  return typeof candidate.success === 'boolean'
}

function parseEventData(data: string): unknown {
  if (data.trim().length === 0) {
    return null
  }

  try {
    return JSON.parse(data) as unknown
  } catch {
    throw new Error('Invalid stream payload')
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function getEventFieldValue(line: string, field: 'event' | 'data'): string | null {
  if (!line.startsWith(`${field}:`)) {
    return null
  }

  return line.slice(field.length + 1).trimStart()
}

function isChatMessage(value: unknown): value is ChatMessage {
  if (!isRecord(value)) {
    return false
  }

  return (
    typeof value.id === 'string' &&
    (value.role === 'user' || value.role === 'assistant') &&
    typeof value.content === 'string' &&
    typeof value.timestamp === 'number'
  )
}

function isChatStructuredPayload(value: unknown): value is ChatStructuredPayload {
  if (!isRecord(value)) {
    return false
  }

  const candidateProfile = value.candidateProfile
  const planSuggestion = value.planSuggestion
  const reviewSummary = value.reviewSummary

  if (candidateProfile !== undefined) {
    if (!isRecord(candidateProfile)) {
      return false
    }

    if (candidateProfile.targetSchool !== undefined && typeof candidateProfile.targetSchool !== 'string') {
      return false
    }

    if (candidateProfile.targetMajor !== undefined && typeof candidateProfile.targetMajor !== 'string') {
      return false
    }

    if (candidateProfile.examSubjects !== undefined && (!Array.isArray(candidateProfile.examSubjects) || !candidateProfile.examSubjects.every((item) => typeof item === 'string'))) {
      return false
    }
  }

  if (planSuggestion !== undefined) {
    if (!isRecord(planSuggestion)) {
      return false
    }

    if (
      typeof planSuggestion.targetSchool !== 'string' ||
      typeof planSuggestion.targetMajor !== 'string' ||
      typeof planSuggestion.currentProgress !== 'string' ||
      typeof planSuggestion.dailyHours !== 'number' ||
      typeof planSuggestion.examDate !== 'string' ||
      !Array.isArray(planSuggestion.examSubjects) ||
      !planSuggestion.examSubjects.every((subject) => typeof subject === 'string') ||
      !Array.isArray(planSuggestion.globalPlan) ||
      !planSuggestion.globalPlan.every((item) => typeof item === 'string') ||
      !Array.isArray(planSuggestion.suggestedPhases) ||
      !planSuggestion.suggestedPhases.every((phase) => isRecord(phase)
        && typeof phase.title === 'string'
        && typeof phase.startDate === 'string'
        && typeof phase.endDate === 'string'
        && typeof phase.goal === 'string'
        && Array.isArray(phase.checklist)
        && phase.checklist.every((item) => typeof item === 'string')) ||
      !Array.isArray(planSuggestion.futureWeeks) ||
      !planSuggestion.futureWeeks.every((week) => isRecord(week)
        && typeof week.title === 'string'
        && typeof week.goal === 'string'
        && typeof week.focus === 'string'
        && Array.isArray(week.tasks)
        && week.tasks.every((item) => typeof item === 'string')
        && (week.dailyPlan === undefined || (Array.isArray(week.dailyPlan)
          && week.dailyPlan.every((day) => isRecord(day)
            && typeof day.dayLabel === 'string'
            && typeof day.focus === 'string'
            && Array.isArray(day.tasks)
            && day.tasks.every((item) => typeof item === 'string')))))
    ) {
      return false
    }
  }

  if (reviewSummary !== undefined) {
    if (!isRecord(reviewSummary)) {
      return false
    }

    if (
      typeof reviewSummary.periodLabel !== 'string'
      || !Array.isArray(reviewSummary.dimensions)
      || !reviewSummary.dimensions.every((item) => isRecord(item) && typeof item.title === 'string' && typeof item.score === 'number' && typeof item.comment === 'string')
      || !Array.isArray(reviewSummary.strengths)
      || !reviewSummary.strengths.every((item) => typeof item === 'string')
      || !Array.isArray(reviewSummary.risks)
      || !reviewSummary.risks.every((item) => typeof item === 'string')
      || !Array.isArray(reviewSummary.nextSteps)
      || !reviewSummary.nextSteps.every((item) => typeof item === 'string')
    ) {
      return false
    }
  }

  return true
}

function getStringField(payload: Record<string, unknown>, key: string): string {
  const value = payload[key]
  if (typeof value !== 'string') {
    throw new Error(`Invalid stream payload: ${key}`)
  }

  return value
}

function getNumberField(payload: Record<string, unknown>, key: string): number {
  const value = payload[key]
  if (typeof value !== 'number') {
    throw new Error(`Invalid stream payload: ${key}`)
  }

  return value
}

function getBooleanField(payload: Record<string, unknown>, key: string): boolean {
  const value = payload[key]
  if (typeof value !== 'boolean') {
    throw new Error(`Invalid stream payload: ${key}`)
  }

  return value
}

function getChatMessageField(payload: Record<string, unknown>, key: string): ChatMessage {
  const value = payload[key]
  if (!isChatMessage(value)) {
    throw new Error(`Invalid stream payload: ${key}`)
  }

  return value
}

function getOptionalStructuredPayload(payload: Record<string, unknown>): ChatStructuredPayload | undefined {
  const value = payload.structuredPayload

  if (value === undefined) {
    return undefined
  }

  if (!isChatStructuredPayload(value)) {
    throw new Error('Invalid stream payload: structuredPayload')
  }

  return value
}

function toChatStreamEvent(event: string, data: string): ChatStreamEvent {
  const parsed = parseEventData(data)
  if (!isRecord(parsed)) {
    throw new Error('Invalid stream payload')
  }

  if (event === 'start') {
    return {
      type: 'start',
      sessionId: getStringField(parsed, 'sessionId'),
      userMessage: getChatMessageField(parsed, 'userMessage'),
      assistantMessage: getChatMessageField(parsed, 'assistantMessage'),
      structuredPayload: getOptionalStructuredPayload(parsed),
    }
  }

  if (event === 'chunk') {
    return {
      type: 'chunk',
      assistantMessageId: getStringField(parsed, 'assistantMessageId'),
      index: getNumberField(parsed, 'index'),
      content: getStringField(parsed, 'content'),
    }
  }

  if (event === 'complete') {
    return {
      type: 'complete',
      sessionId: getStringField(parsed, 'sessionId'),
      assistantMessage: getChatMessageField(parsed, 'assistantMessage'),
      structuredPayload: getOptionalStructuredPayload(parsed),
    }
  }

  if (event === 'error') {
    return {
      type: 'error',
      sessionId: getStringField(parsed, 'sessionId'),
      assistantMessage: getChatMessageField(parsed, 'assistantMessage'),
      message: getStringField(parsed, 'message'),
      code: getStringField(parsed, 'code'),
      retryable: getBooleanField(parsed, 'retryable'),
      statusCode: getNumberField(parsed, 'statusCode'),
      structuredPayload: getOptionalStructuredPayload(parsed),
    }
  }

  throw new Error(`Unsupported stream event: ${event}`)
}

async function throwJsonError(response: Response): Promise<never> {
  const contentType = response.headers.get('content-type') ?? ''

  if (contentType.includes('application/json')) {
    let parsed: unknown

    try {
      parsed = await response.json()
    } catch {
      throw new Error('Invalid stream error response')
    }

    if (!isStreamErrorResponse(parsed)) {
      throw new Error('Invalid stream error response')
    }

    throw new Error(parsed.error ?? 'Stream request failed')
  }

  const message = (await response.text()).trim()
  throw new Error(message || 'Stream request failed')
}

export async function* streamChatSessionMessage(
  sessionId: string,
  message: string,
  options?: {
    signal?: AbortSignal
    scene?: ChatScene
    profileHint?: CandidateProfile
  },
): AsyncGenerator<ChatStreamEvent, void, unknown> {
  const scene = options?.scene ?? 'general'
  const authSession = readAuthSession()
  const response = await fetch(resolveApiUrl(`/chat/sessions/${sessionId}/messages/stream`), {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json; charset=UTF-8',
      Accept: 'text/event-stream',
      ...(authSession ? { Authorization: `Bearer ${authSession.token}` } : {}),
    },
    body: JSON.stringify({ message, scene, profileHint: options?.profileHint }),
    signal: options?.signal,
  })

  if (!response.ok) {
    await throwJsonError(response)
  }

  if (response.body === null) {
    throw new Error('Stream response body is empty')
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''

  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) {
        break
      }

      buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n')
      const frames = buffer.split('\n\n')
      buffer = frames.pop() ?? ''

      for (const frame of frames) {
        const lines = frame.split('\n')
        const eventName = lines
          .map((line) => getEventFieldValue(line, 'event'))
          .find((value): value is string => value !== null)
        const dataLines = lines
          .map((line) => getEventFieldValue(line, 'data'))
          .filter((value): value is string => value !== null)

        if (!eventName) {
          continue
        }

        yield toChatStreamEvent(eventName, dataLines.join('\n'))
      }
    }

    const finalFrame = buffer.trim()
    if (finalFrame.length > 0) {
      const lines = finalFrame.split('\n')
      const eventName = lines
        .map((line) => getEventFieldValue(line, 'event'))
        .find((value): value is string => value !== null)
      const dataLines = lines
        .map((line) => getEventFieldValue(line, 'data'))
        .filter((value): value is string => value !== null)

      if (eventName) {
        yield toChatStreamEvent(eventName, dataLines.join('\n'))
      }
    }
  } finally {
    reader.releaseLock()
  }
}
