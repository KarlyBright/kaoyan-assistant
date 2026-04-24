import type {
  AuthSession,
  AuthUser,
  ChatStructuredPayload,
  ChatMessage,
  ChatSession,
  CheckInRecord,
  Milestone,
  Phase,
  PlanSuggestion,
  SuggestedPhase,
  ReviewSummary,
  StudyPlanMeta,
  StudyPlanProfile,
  StudyPlanData,
  Task,
  WeeklyPlan,
  UpdateUserProfilePayload,
  UserProfile,
} from './types'
import { readAuthSession } from './auth'

interface ApiResponse<T> {
  success: boolean
  data?: T | null
  error?: string | null
  meta?: unknown
}

interface RequestOptions {
  readonly allowEmpty?: boolean
}

function isAuthUser(value: unknown): value is AuthUser {
  return isRecord(value)
    && typeof value.id === 'string'
    && typeof value.username === 'string'
    && typeof value.nickname === 'string'
    && (value.avatar === undefined || value.avatar === null || typeof value.avatar === 'string')
    && (value.signature === undefined || value.signature === null || typeof value.signature === 'string')
    && (value.status === undefined || value.status === null || value.status === 'online' || value.status === 'offline')
    && (value.targetSchool === undefined || value.targetSchool === null || typeof value.targetSchool === 'string')
    && (value.targetMajor === undefined || value.targetMajor === null || typeof value.targetMajor === 'string')
    && (value.examSubjects === undefined || value.examSubjects === null || (Array.isArray(value.examSubjects) && value.examSubjects.every((item) => typeof item === 'string')))
}

function isAuthSession(value: unknown): value is AuthSession {
  return isRecord(value)
    && typeof value.token === 'string'
    && isAuthUser(value.user)
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function isPriority(value: unknown): value is 'high' | 'medium' | 'low' {
  return value === 'high' || value === 'medium' || value === 'low'
}

function isTask(value: unknown): value is Task {
  if (!isRecord(value)) {
    return false
  }

  return (
    typeof value.id === 'string' &&
    typeof value.title === 'string' &&
    typeof value.completed === 'boolean' &&
    typeof value.date === 'string' &&
    (value.duration === undefined || value.duration === null || typeof value.duration === 'number') &&
    (value.priority === undefined || value.priority === null || isPriority(value.priority)) &&
    (value.sourceType === undefined || value.sourceType === null || typeof value.sourceType === 'string') &&
    (value.planId === undefined || value.planId === null || typeof value.planId === 'string') &&
    (value.phaseId === undefined || value.phaseId === null || typeof value.phaseId === 'string') &&
    (value.weekId === undefined || value.weekId === null || typeof value.weekId === 'string') &&
    (value.subject === undefined || value.subject === null || typeof value.subject === 'string') &&
    (value.taskType === undefined || value.taskType === null || typeof value.taskType === 'string') &&
    (value.sortOrder === undefined || value.sortOrder === null || typeof value.sortOrder === 'number')
  )
}

function isSuggestedDay(value: unknown): value is { dayLabel: string; focus: string; tasks: string[] } {
  return isRecord(value)
    && typeof value.dayLabel === 'string'
    && typeof value.focus === 'string'
    && Array.isArray(value.tasks)
    && value.tasks.every((task) => typeof task === 'string')
}

function isSuggestedWeek(value: unknown): value is { title: string; goal: string; focus: string; tasks: string[]; dailyPlan?: { dayLabel: string; focus: string; tasks: string[] }[] } {
  return isRecord(value)
    && typeof value.title === 'string'
    && typeof value.goal === 'string'
    && typeof value.focus === 'string'
    && Array.isArray(value.tasks)
    && value.tasks.every((task) => typeof task === 'string')
    && (value.dailyPlan === undefined || (Array.isArray(value.dailyPlan) && value.dailyPlan.every((day) => isSuggestedDay(day))))
}

function isSuggestedPhase(value: unknown): value is SuggestedPhase {
  return isRecord(value)
    && typeof value.title === 'string'
    && typeof value.startDate === 'string'
    && typeof value.endDate === 'string'
    && typeof value.goal === 'string'
    && Array.isArray(value.checklist)
    && value.checklist.every((item) => typeof item === 'string')
}

function isPlanSuggestion(value: unknown): value is PlanSuggestion {
  return isRecord(value)
    && typeof value.targetSchool === 'string'
    && typeof value.targetMajor === 'string'
    && typeof value.currentProgress === 'string'
    && typeof value.dailyHours === 'number'
    && typeof value.examDate === 'string'
    && Array.isArray(value.examSubjects)
    && value.examSubjects.every((subject) => typeof subject === 'string')
    && Array.isArray(value.globalPlan)
    && value.globalPlan.every((item) => typeof item === 'string')
    && Array.isArray(value.suggestedPhases)
    && value.suggestedPhases.every((item) => isSuggestedPhase(item))
    && Array.isArray(value.futureWeeks)
    && value.futureWeeks.every((item) => isSuggestedWeek(item))
}

function isReviewDimension(value: unknown): value is { title: string; score: number; comment: string } {
  return isRecord(value)
    && typeof value.title === 'string'
    && typeof value.score === 'number'
    && typeof value.comment === 'string'
}

function isReviewSummary(value: unknown): value is ReviewSummary {
  return isRecord(value)
    && typeof value.periodLabel === 'string'
    && Array.isArray(value.dimensions)
    && value.dimensions.every((item) => isReviewDimension(item))
    && Array.isArray(value.strengths)
    && value.strengths.every((item) => typeof item === 'string')
    && Array.isArray(value.risks)
    && value.risks.every((item) => typeof item === 'string')
    && Array.isArray(value.nextSteps)
    && value.nextSteps.every((item) => typeof item === 'string')
}

function normalizeTask(task: Task): Task {
  return {
    ...task,
    duration: task.duration ?? undefined,
    priority: task.priority ?? undefined,
    sourceType: task.sourceType ?? undefined,
    planId: task.planId ?? undefined,
    phaseId: task.phaseId ?? undefined,
    weekId: task.weekId ?? undefined,
    subject: task.subject ?? undefined,
    taskType: task.taskType ?? undefined,
    sortOrder: task.sortOrder ?? undefined,
  }
}

function isMilestone(value: unknown): value is Milestone {
  if (!isRecord(value)) {
    return false
  }

  return (
    typeof value.id === 'string' &&
    typeof value.title === 'string' &&
    typeof value.description === 'string' &&
    typeof value.deadline === 'string' &&
    typeof value.progress === 'number' &&
    typeof value.subtaskTotal === 'number' &&
    typeof value.subtaskDone === 'number' &&
    (value.sourceType === undefined || value.sourceType === null || typeof value.sourceType === 'string')
  )
}

function isWeeklyPlan(value: unknown): value is WeeklyPlan {
  if (!isRecord(value)) {
    return false
  }

  return (
    typeof value.id === 'string' &&
    (value.phaseId === undefined || value.phaseId === null || typeof value.phaseId === 'string') &&
    typeof value.weekIndex === 'number' &&
    typeof value.weekLabel === 'string' &&
    typeof value.startDate === 'string' &&
    typeof value.endDate === 'string' &&
    typeof value.goal === 'string' &&
    typeof value.focus === 'string' &&
    typeof value.summary === 'string' &&
    Array.isArray(value.focusSubjects) &&
    value.focusSubjects.every((subject) => typeof subject === 'string') &&
    typeof value.subjectDistribution === 'string' &&
    typeof value.progress === 'number' &&
    typeof value.status === 'string' &&
    (value.dailyPlan === undefined || value.dailyPlan === null || (Array.isArray(value.dailyPlan) && value.dailyPlan.every((day) => isSuggestedDay(day))))
  )
}

function isStudyPlanMeta(value: unknown): value is StudyPlanMeta {
  return isRecord(value) && typeof value.id === 'string' && typeof value.version === 'number' && typeof value.status === 'string'
}

function isPhase(value: unknown): value is Phase {
  return (
    isRecord(value) &&
    typeof value.id === 'string' &&
    typeof value.name === 'string' &&
    typeof value.startDate === 'string' &&
    typeof value.endDate === 'string' &&
    typeof value.goal === 'string' &&
    typeof value.completionCriteria === 'string' &&
    typeof value.sortOrder === 'number' &&
    typeof value.progress === 'number' &&
    (value.sourceType === undefined || value.sourceType === null || typeof value.sourceType === 'string')
  )
}

function isStudyPlanProfile(value: unknown): value is StudyPlanProfile {
  if (!isRecord(value)) {
    return false
  }

  return (
    typeof value.planId === 'string' &&
    typeof value.planVersion === 'number' &&
    typeof value.planStatus === 'string' &&
    typeof value.targetSchool === 'string' &&
    typeof value.targetMajor === 'string' &&
    Array.isArray(value.examSubjects) &&
    value.examSubjects.every((subject) => typeof subject === 'string') &&
    typeof value.dailyHours === 'number' &&
    typeof value.currentProgress === 'string' &&
    typeof value.examDate === 'string' &&
    typeof value.confirmedAt === 'number' &&
    typeof value.updatedAt === 'number'
  )
}

function isStudyPlanData(value: unknown): value is StudyPlanData {
  if (!isRecord(value)) {
    return false
  }

  return (
    (value.plan === null || value.plan === undefined || isStudyPlanMeta(value.plan)) &&
    Array.isArray(value.phases) &&
    value.phases.every((phase) => isPhase(phase)) &&
    Array.isArray(value.tasks) &&
    value.tasks.every((task) => isTask(task)) &&
    Array.isArray(value.milestones) &&
    value.milestones.every((milestone) => isMilestone(milestone)) &&
    Array.isArray(value.weeklyPlans) &&
    value.weeklyPlans.every((weeklyPlan) => isWeeklyPlan(weeklyPlan)) &&
    (value.profile === null || value.profile === undefined || isStudyPlanProfile(value.profile))
  )
}

function isChatMessage(value: unknown): value is ChatMessage {
  if (!isRecord(value)) {
    return false
  }

  return (
    typeof value.id === 'string' &&
    (value.role === 'user' || value.role === 'assistant') &&
    typeof value.content === 'string' &&
    typeof value.timestamp === 'number' &&
    (value.status === undefined ||
      value.status === 'pending' ||
      value.status === 'completed' ||
      value.status === 'failed') &&
    (value.structuredPayload === undefined || isChatStructuredPayload(value.structuredPayload))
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
    if (!isPlanSuggestion(planSuggestion)) {
      return false
    }
  }

  if (reviewSummary !== undefined) {
    if (!isReviewSummary(reviewSummary)) {
      return false
    }
  }

  return true
}

function isChatSessionListItem(value: unknown): value is ChatSessionListItem {
  if (!isRecord(value)) {
    return false
  }

  return (
    typeof value.id === 'string' &&
    typeof value.title === 'string' &&
    typeof value.createdAt === 'number' &&
    typeof value.updatedAt === 'number'
  )
}

function isCheckInRecord(value: unknown): value is CheckInRecord {
  if (!isRecord(value)) {
    return false
  }

  return (
    typeof value.date === 'string' &&
    typeof value.checked === 'boolean'
  )
}

function isUserProfileStatus(value: unknown): value is UserProfile['status'] {
  return value === 'online' || value === 'offline'
}

function isUserProfilePatch(value: unknown): value is Partial<UserProfile> {
  if (!isRecord(value)) {
    return false
  }

  return (
    (value.avatar === undefined || typeof value.avatar === 'string') &&
    (value.nickname === undefined || typeof value.nickname === 'string') &&
    (value.signature === undefined || typeof value.signature === 'string') &&
    (value.status === undefined || isUserProfileStatus(value.status)) &&
    (value.targetSchool === undefined || typeof value.targetSchool === 'string') &&
    (value.targetMajor === undefined || typeof value.targetMajor === 'string')
  )
}

function isUserProfileUpdateResponse(value: unknown): value is { profile: Partial<UserProfile> } {
  if (!isRecord(value) || !('profile' in value)) {
    return false
  }

  return isUserProfilePatch(value.profile)
}

function assertValidPayload<T>(value: unknown, predicate: (value: unknown) => value is T, message: string): T {
  if (!predicate(value)) {
    throw new ApiError(message, 200)
  }

  return value
}

export class ApiError extends Error {
  readonly status: number

  constructor(message: string, status: number) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

function getApiBaseUrl(): string {
  const rawBaseUrl = import.meta.env.VITE_API_BASE_URL
  if (rawBaseUrl) {
    return rawBaseUrl.replace(/\/$/, '')
  }

  return import.meta.env.DEV ? '/api' : ''
}

export function resolveApiUrl(path: string): string {
  const baseUrl = getApiBaseUrl()
  return baseUrl ? `${baseUrl}${path}` : path
}

function getDefaultErrorMessage(status: number): string {
  if (status >= 500) {
    return 'Server error'
  }

  return 'Request failed'
}

function isApiResponse<T>(value: unknown): value is ApiResponse<T> {
  if (typeof value !== 'object' || value === null) {
    return false
  }

  const candidate = value as Record<string, unknown>
  return typeof candidate.success === 'boolean'
}

async function parseJsonResponse<T>(response: Response): Promise<ApiResponse<T> | null> {
  const contentType = response.headers.get('content-type') ?? ''
  if (!contentType.includes('application/json')) {
    return null
  }

  let parsed: unknown

  try {
    parsed = await response.json()
  } catch {
    throw new ApiError('Invalid API response', response.status)
  }

  if (!isApiResponse<T>(parsed)) {
    throw new ApiError('Invalid API response', response.status)
  }

  return parsed
}

async function request<T>(path: string, init?: RequestInit, options?: RequestOptions): Promise<T> {
  const authSession = readAuthSession()
  const response = await fetch(resolveApiUrl(path), {
    ...init,
    headers: {
      'Content-Type': 'application/json; charset=UTF-8',
      ...(authSession ? { Authorization: `Bearer ${authSession.token}` } : {}),
      ...(init?.headers ?? {}),
    },
  })

  const payload = await parseJsonResponse<T>(response)

  if (!response.ok) {
    throw new ApiError(
      payload?.error ?? getDefaultErrorMessage(response.status),
      response.status,
    )
  }

  if (response.status === 204) {
    return undefined as T
  }

  if (payload === null) {
    if (options?.allowEmpty) {
      return undefined as T
    }

    throw new ApiError('Invalid API response', response.status)
  }

  if (!payload.success) {
    throw new ApiError(payload.error ?? 'Invalid API response', response.status)
  }

  if (payload.data === undefined || payload.data === null) {
    if (options?.allowEmpty) {
      return undefined as T
    }

    throw new ApiError(payload.error ?? 'Invalid API response', response.status)
  }

  return payload.data
}

export interface StudyTaskPayload {
  readonly title: string
  readonly completed?: boolean
  readonly date?: string
  readonly duration?: number
  readonly priority?: 'high' | 'medium' | 'low'
}

export async function register(payload: { username: string; password: string; nickname: string }): Promise<AuthSession> {
  const response = await request<AuthSession>('/auth/register', {
    method: 'POST',
    body: JSON.stringify(payload),
  })

  if (!isAuthSession(response)) {
    throw new ApiError('Invalid auth response', 200)
  }

  return response
}

export async function login(payload: { username: string; password: string }): Promise<AuthSession> {
  const response = await request<AuthSession>('/auth/login', {
    method: 'POST',
    body: JSON.stringify(payload),
  })

  if (!isAuthSession(response)) {
    throw new ApiError('Invalid auth response', 200)
  }

  return response
}

export async function getCurrentUser(): Promise<AuthUser> {
  const response = await request<AuthUser>('/auth/me')
  if (!isAuthUser(response)) {
    throw new ApiError('Invalid auth user response', 200)
  }
  return response
}

export async function logout(): Promise<void> {
  await request<void>('/auth/logout', { method: 'POST' }, { allowEmpty: true })
}

export interface StudyPlanProfilePayload {
  readonly targetSchool: string
  readonly targetMajor: string
  readonly examSubjects: string[]
  readonly dailyHours: number
  readonly currentProgress: string
  readonly examDate: string
}

export interface StudyPhasePayload {
  readonly name: string
  readonly startDate: string
  readonly endDate: string
  readonly goal: string
  readonly completionCriteria: string
  readonly progress?: number
}

export interface StudyWeeklyPlanPayload {
  readonly phaseId?: string
  readonly weekLabel: string
  readonly startDate: string
  readonly endDate: string
  readonly goal: string
  readonly focus: string
  readonly summary: string
  readonly focusSubjects: string[]
  readonly subjectDistribution: string
}

export interface StudyMilestonePayload {
  readonly title: string
  readonly description?: string
  readonly deadline: string
  readonly progress?: number
  readonly subtaskTotal?: number
  readonly subtaskDone?: number
}

export async function getStudyPlan(): Promise<StudyPlanData> {
  const payload = await request<StudyPlanData>('/study-plan')
  return assertValidPayload(payload, isStudyPlanData, 'Invalid study plan payload')
}

export async function updateStudyPlanProfile(payload: StudyPlanProfilePayload): Promise<StudyPlanData> {
  const response = await request<StudyPlanData>('/study-plan/profile', {
    method: 'PUT',
    body: JSON.stringify(payload),
  })

  return assertValidPayload(response, isStudyPlanData, 'Invalid study plan payload')
}

export async function resetStudyPlan(): Promise<void> {
  await request<void>('/study-plan/reset', {
    method: 'DELETE',
  }, {
    allowEmpty: true,
  })
}

export async function createWeeklyPlan(payload: StudyWeeklyPlanPayload): Promise<WeeklyPlan> {
  const response = await request<WeeklyPlan>('/study-plan/weeks', {
    method: 'POST',
    body: JSON.stringify(payload),
  })

  return assertValidPayload(response, isWeeklyPlan, 'Invalid weekly plan payload')
}

export async function updateWeeklyPlan(weekId: string, payload: StudyWeeklyPlanPayload): Promise<WeeklyPlan> {
  const response = await request<WeeklyPlan>(`/study-plan/weeks/${weekId}`, {
    method: 'PATCH',
    body: JSON.stringify(payload),
  })

  return assertValidPayload(response, isWeeklyPlan, 'Invalid weekly plan payload')
}

export async function createStudyPhase(payload: StudyPhasePayload): Promise<Phase> {
  const phase = await request<Phase>('/study-plan/phases', {
    method: 'POST',
    body: JSON.stringify(payload),
  })

  return assertValidPayload(phase, isPhase, 'Invalid phase payload')
}

export async function updateStudyPhase(phaseId: string, payload: StudyPhasePayload): Promise<Phase> {
  const phase = await request<Phase>(`/study-plan/phases/${phaseId}`, {
    method: 'PATCH',
    body: JSON.stringify(payload),
  })

  return assertValidPayload(phase, isPhase, 'Invalid phase payload')
}

export async function deleteStudyPhase(phaseId: string): Promise<void> {
  await request<void>(`/study-plan/phases/${phaseId}`, {
    method: 'DELETE',
  }, {
    allowEmpty: true,
  })
}

export async function createStudyTask(payload: StudyTaskPayload): Promise<Task> {
  const createdTask = await request<Task>('/study-plan/tasks', {
    method: 'POST',
    body: JSON.stringify(payload),
  })

  return normalizeTask(assertValidPayload(createdTask, isTask, 'Invalid task payload'))
}

export async function updateStudyTask(taskId: string, payload: StudyTaskPayload): Promise<Task> {
  const updatedTask = await request<Task>(`/study-plan/tasks/${taskId}`, {
    method: 'PATCH',
    body: JSON.stringify(payload),
  })

  return normalizeTask(assertValidPayload(updatedTask, isTask, 'Invalid task payload'))
}

export async function deleteStudyTask(taskId: string): Promise<void> {
  await request<void>(`/study-plan/tasks/${taskId}`, {
    method: 'DELETE',
  }, {
    allowEmpty: true,
  })
}

export async function createStudyMilestone(payload: StudyMilestonePayload): Promise<Milestone> {
  const milestone = await request<Milestone>('/study-plan/milestones', {
    method: 'POST',
    body: JSON.stringify(payload),
  })

  return assertValidPayload(milestone, isMilestone, 'Invalid milestone payload')
}

export async function updateStudyMilestone(
  milestoneId: string,
  payload: StudyMilestonePayload,
): Promise<Milestone> {
  const milestone = await request<Milestone>(`/study-plan/milestones/${milestoneId}`, {
    method: 'PATCH',
    body: JSON.stringify(payload),
  })

  return assertValidPayload(milestone, isMilestone, 'Invalid milestone payload')
}

export async function deleteStudyMilestone(milestoneId: string): Promise<void> {
  await request<void>(`/study-plan/milestones/${milestoneId}`, {
    method: 'DELETE',
  }, {
    allowEmpty: true,
  })
}

interface ChatSessionListItem extends Omit<ChatSession, 'messages' | 'messagesLoaded'> {
  readonly messages?: never
  readonly messagesLoaded?: never
}

export async function getChatSessions(): Promise<ChatSession[]> {
  return getChatSessionsByScene('general')
}

export type ChatScene = 'general' | 'mood'

export type MoodAnalysisType = 'happy' | 'neutral' | 'confused' | 'anxious' | 'stressed'

function withScene(path: string, scene: ChatScene): string {
  const separator = path.includes('?') ? '&' : '?'
  return `${path}${separator}scene=${scene}`
}

export async function getChatSessionsByScene(scene: ChatScene): Promise<ChatSession[]> {
  const sessions = await request<ChatSessionListItem[]>(withScene('/chat/sessions', scene))

  if (!Array.isArray(sessions) || !sessions.every((session) => isChatSessionListItem(session))) {
    throw new ApiError('Invalid chat sessions payload', 200)
  }

  return sessions.map((session) => ({
    ...session,
    messages: [],
    messagesLoaded: false,
  }))
}

export async function createChatSession(firstQuestion?: string): Promise<ChatSession> {
  return createChatSessionByScene('general', firstQuestion)
}

export async function createChatSessionByScene(scene: ChatScene, firstQuestion?: string): Promise<ChatSession> {
  const session = await request<ChatSessionListItem>('/chat/sessions', {
    method: 'POST',
    body: JSON.stringify(firstQuestion ? { firstQuestion, scene } : { scene }),
  })

  const validSession = assertValidPayload(session, isChatSessionListItem, 'Invalid chat session payload')

  return {
    ...validSession,
    messages: [],
    messagesLoaded: true,
  }
}

export async function analyzeMoodMessage(message: string): Promise<MoodAnalysisType> {
  const response = await request<{ moodType: MoodAnalysisType }>('/chat/sessions/mood-analysis', {
    method: 'POST',
    body: JSON.stringify({ message }),
  })

  if (!isRecord(response) || typeof response.moodType !== 'string') {
    throw new ApiError('Invalid mood analysis payload', 200)
  }

  if (!['happy', 'neutral', 'confused', 'anxious', 'stressed'].includes(response.moodType)) {
    throw new ApiError('Invalid mood analysis type', 200)
  }

  return response.moodType
}

export async function getChatSessionMessages(sessionId: string): Promise<ChatMessage[]> {
  return getChatSessionMessagesByScene(sessionId, 'general')
}

export async function getChatSessionMessagesByScene(sessionId: string, scene: ChatScene): Promise<ChatMessage[]> {
  const messages = await request<ChatMessage[]>(withScene(`/chat/sessions/${sessionId}/messages`, scene))

  if (!Array.isArray(messages) || !messages.every((message) => isChatMessage(message))) {
    throw new ApiError('Invalid chat messages payload', 200)
  }

  return messages
}

export async function deleteChatSession(sessionId: string): Promise<void> {
  await deleteChatSessionByScene(sessionId, 'general')
}

export async function deleteChatSessionByScene(sessionId: string, scene: ChatScene): Promise<void> {
  await request<void>(withScene(`/chat/sessions/${sessionId}`, scene), {
    method: 'DELETE',
  }, {
    allowEmpty: true,
  })
}

export async function createCheckIn(date: string): Promise<CheckInRecord> {
  const checkIn = await request<CheckInRecord>('/check-ins', {
    method: 'POST',
    body: JSON.stringify({ date }),
  })

  return assertValidPayload(checkIn, isCheckInRecord, 'Invalid check-in payload')
}

export async function updateUserProfile(payload: UpdateUserProfilePayload): Promise<Partial<UserProfile>> {
  const profileResponse = await request<{ profile: Partial<UserProfile> }>('/users/profile', {
    method: 'PUT',
    body: JSON.stringify(payload),
  })

  const validResponse = assertValidPayload(
    profileResponse,
    isUserProfileUpdateResponse,
    'Invalid user profile payload',
  )

  return validResponse.profile
}

export async function confirmStudyPlanTarget(payload: { targetSchool: string; targetMajor: string; examSubjects?: string[] }): Promise<StudyPlanData> {
  const response = await request<StudyPlanData>('/study-plan/profile/target', {
    method: 'PATCH',
    body: JSON.stringify(payload),
  })

  return assertValidPayload(response, isStudyPlanData, 'Invalid study plan payload')
}

export async function importStudyPlanSuggestion(payload: PlanSuggestion): Promise<StudyPlanData> {
  const response = await request<StudyPlanData>('/study-plan/import-suggestion', {
    method: 'POST',
    body: JSON.stringify(payload),
  })

  return assertValidPayload(response, isStudyPlanData, 'Invalid study plan payload')
}
