export type MessageRole = 'user' | 'assistant'

export type ChatMessageStatus = 'pending' | 'completed' | 'failed'

export interface CandidateProfile {
  targetSchool?: string
  targetMajor?: string
  examSubjects?: string[]
}

export interface SuggestedWeek {
  title: string
  goal: string
  focus: string
  tasks: string[]
  dailyPlan?: SuggestedDay[]
}

export interface SuggestedDay {
  dayLabel: string
  focus: string
  tasks: string[]
}

export interface SuggestedPhase {
  title: string
  startDate: string
  endDate: string
  goal: string
  checklist: string[]
}

export interface PlanSuggestion {
  targetSchool: string
  targetMajor: string
  currentProgress: string
  dailyHours: number
  examDate: string
  examSubjects: string[]
  globalPlan: string[]
  suggestedPhases: SuggestedPhase[]
  futureWeeks: SuggestedWeek[]
}

export interface ReviewDimension {
  title: string
  score: number
  comment: string
}

export interface ReviewSummary {
  periodLabel: string
  dimensions: ReviewDimension[]
  strengths: string[]
  risks: string[]
  nextSteps: string[]
}

export interface ChatStructuredPayload {
  candidateProfile?: CandidateProfile
  planSuggestion?: PlanSuggestion
  reviewSummary?: ReviewSummary
}

export interface ChatMessage {
  id: string
  role: MessageRole
  content: string
  timestamp: number
  status?: ChatMessageStatus
  structuredPayload?: ChatStructuredPayload
}

export interface ChatSession {
  id: string
  title: string
  messages: ChatMessage[]
  createdAt: number
  updatedAt: number
  messagesLoaded?: boolean
}

export interface ChatData {
  sessions: ChatSession[]
  activeSessionId: string | null
}

export interface CheckInRecord {
  date: string
  checked: boolean
}

export interface UserProfile {
  avatar: string
  nickname: string
  signature: string
  status: 'online' | 'offline'
  targetSchool?: string
  targetMajor?: string
  examSubjects?: string[]
}

export interface AuthUser {
  id: string
  username: string
  nickname: string
  avatar?: string
  signature?: string
  status?: 'online' | 'offline'
  targetSchool?: string
  targetMajor?: string
  examSubjects?: string[]
}

export interface AuthSession {
  token: string
  user: AuthUser
}

export interface UpdateUserProfilePayload {
  targetSchool?: string
  targetMajor?: string
  examSubjects?: string[]
}

export type PlanView = 'daily' | 'weekly' | 'global'
export type Priority = 'high' | 'medium' | 'low'

export interface Task {
  id: string
  title: string
  completed: boolean
  date: string
  duration?: number
  priority?: Priority
  sourceType?: string
  planId?: string
  phaseId?: string
  weekId?: string
  subject?: string
  taskType?: string
  sortOrder?: number
}

export interface Milestone {
  id: string
  title: string
  description: string
  deadline: string
  progress: number
  subtaskTotal: number
  subtaskDone: number
  sourceType?: string
}

export interface WeeklyPlan {
  id: string
  phaseId?: string
  weekIndex: number
  weekLabel: string
  startDate: string
  endDate: string
  goal: string
  focus: string
  summary: string
  focusSubjects: string[]
  subjectDistribution: string
  progress: number
  status: string
  dailyPlan?: SuggestedDay[]
}

export interface StudyPlanMeta {
  id: string
  version: number
  status: string
}

export interface Phase {
  id: string
  name: string
  startDate: string
  endDate: string
  goal: string
  completionCriteria: string
  sortOrder: number
  progress: number
  sourceType?: string
}

export interface StudyPlanProfile {
  planId: string
  planVersion: number
  planStatus: string
  targetSchool: string
  targetMajor: string
  examSubjects: string[]
  dailyHours: number
  currentProgress: string
  examDate: string
  confirmedAt: number
  updatedAt: number
}

export interface StudyPlanData {
  plan: StudyPlanMeta | null
  phases: Phase[]
  tasks: Task[]
  milestones: Milestone[]
  weeklyPlans: WeeklyPlan[]
  profile: StudyPlanProfile | null
}

// ── Mood page types ──

export type MoodType = 'happy' | 'anxious' | 'stressed' | 'confused' | 'neutral'

export interface MoodRecord {
  id: string
  content: string
  moodType: MoodType
  timestamp: number
  tags: string[]
  relatedStudyData?: {
    completionRate: number
    studyHours: number
  }
}

export interface MoodChatMessage {
  id: string
  role: 'user' | 'assistant'
  content: string
  timestamp: number
}

export interface MoodSession {
  id: string
  moodType: MoodType
  messages: MoodChatMessage[]
  createdAt: number
  updatedAt: number
}

export interface MoodAnalysis {
  recentTrend: 'improving' | 'stable' | 'declining'
  stressLevel: 1 | 2 | 3 | 4 | 5
  commonTriggers: string[]
  suggestions: string[]
}

export interface MoodData {
  sessions: MoodSession[]
  activeSessionId: string | null
}

export type MoodFilter = 'all' | MoodType
