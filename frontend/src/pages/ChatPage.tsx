import { useState, useEffect, useRef, useCallback } from 'react'
import { motion, AnimatePresence } from 'framer-motion'
import { Plus, SendHorizonal, Square, Menu, Bot, Sparkles, Trash2 } from 'lucide-react'
import ReactMarkdown from 'react-markdown'
import remarkGfm from 'remark-gfm'
import { useNavigate } from 'react-router-dom'
import { PageHeader } from '../components/PageHeader'
import { markTodayCheckIn } from '../lib/checkins'
import { type Locale } from '../lib/copy'
import { getCopy } from '../lib/copy'
import {
  confirmStudyPlanTarget,
  createCheckIn,
  createChatSessionByScene,
  deleteChatSessionByScene,
  getChatSessionMessagesByScene,
  getChatSessionsByScene,
  importStudyPlanSuggestion,
} from '../lib/api'
import { streamChatSessionMessage } from '../lib/chat-stream'
import { readStorage, writeStorage } from '../lib/storage'
import { getScopedStorageKey } from '../lib/auth'
import type { CandidateProfile, ChatData, ChatMessage, PlanSuggestion, UpdateUserProfilePayload, UserProfile } from '../lib/types'

const USER_PROFILE_KEY = 'kaoyan-user-profile'
const LEGACY_DRAFT_MOTTO = '手动创建的草稿计划'
const DEFAULT_MOTTO = '先稳住节奏，再慢慢变强'

const DIGIT_DAILY_HOURS_PATTERN = /(\d+)\s*(?:个)?\s*(?:小时|h|hours?)/i
const ZH_DAILY_HOURS_PATTERN = /([零一二两三四五六七八九十]+)\s*个?\s*(?:小时|钟头)/

function normalizeMotto(value?: string): string {
  const trimmed = value?.trim() ?? ''
  if (!trimmed || trimmed === LEGACY_DRAFT_MOTTO) {
    return DEFAULT_MOTTO
  }
  return trimmed
}

function parseChineseDigit(value: string): number | null {
  const normalized = value.trim().replace(/两/g, '二')
  const digitMap: Record<string, number> = {
    零: 0,
    一: 1,
    二: 2,
    三: 3,
    四: 4,
    五: 5,
    六: 6,
    七: 7,
    八: 8,
    九: 9,
  }

  if (normalized === '十') {
    return 10
  }
  if (normalized.includes('十')) {
    const [tensRaw, onesRaw] = normalized.split('十')
    const tens = tensRaw ? digitMap[tensRaw] ?? null : 1
    const ones = onesRaw ? digitMap[onesRaw] ?? null : 0
    if (tens === null || ones === null) {
      return null
    }
    return tens * 10 + ones
  }
  return digitMap[normalized] ?? null
}

function parseDailyHoursIntent(content: string): number | null {
  const digitMatch = content.match(DIGIT_DAILY_HOURS_PATTERN)
  if (digitMatch) {
    return Number.parseInt(digitMatch[1], 10)
  }

  const zhMatch = content.match(ZH_DAILY_HOURS_PATTERN)
  if (!zhMatch) {
    return null
  }

  return parseChineseDigit(zhMatch[1])
}

function applyPlanSuggestionOverrides(
  structuredPayload: ChatMessage['structuredPayload'] | undefined,
  overrides: { dailyHours?: number; motto?: string },
): ChatMessage['structuredPayload'] | undefined {
  if (!structuredPayload?.planSuggestion) {
    return structuredPayload
  }

  return {
    ...structuredPayload,
    planSuggestion: {
      ...structuredPayload.planSuggestion,
      dailyHours: overrides.dailyHours ?? structuredPayload.planSuggestion.dailyHours,
      currentProgress: normalizeMotto(overrides.motto ?? structuredPayload.planSuggestion.currentProgress),
    },
  }
}

function createLocalMessageId(prefix: 'user' | 'assistant'): string {
  return `local-${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
}

function relativeTime(timestamp: number, locale: Locale): string {
  const t = getCopy(locale)
  const seconds = Math.floor((Date.now() - timestamp) / 1000)
  if (seconds < 60) return t.chat.justNow
  const minutes = Math.floor(seconds / 60)
  if (minutes < 60) return `${minutes} ${t.chat.minutesAgo}`
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return `${hours} ${t.chat.hoursAgo}`
  const days = Math.floor(hours / 24)
  if (days === 1) return t.chat.yesterday
  return `${days} ${t.chat.daysAgo}`
}

function getSyncPayload(candidateProfile: CandidateProfile): UpdateUserProfilePayload {
  const payload: UpdateUserProfilePayload = {}

  if (candidateProfile.targetSchool) {
    payload.targetSchool = candidateProfile.targetSchool
  }

  if (candidateProfile.targetMajor) {
    payload.targetMajor = candidateProfile.targetMajor
  }

  if (candidateProfile.examSubjects?.length) {
    payload.examSubjects = candidateProfile.examSubjects
  }

  return payload
}

function hasSyncableCandidateProfile(candidateProfile?: CandidateProfile): candidateProfile is CandidateProfile {
  if (!candidateProfile) {
    return false
  }

  return Boolean(candidateProfile.targetSchool || candidateProfile.targetMajor || (candidateProfile.examSubjects && candidateProfile.examSubjects.length > 0))
}

function parseExplicitTargetIntent(content: string): CandidateProfile | null {
  const normalizedContent = content.trim()

  if (!normalizedContent) {
    return null
  }

  const chinesePattern = /(?:我)?(?:想|准备|打算)?(?:要)?(?:报考|考|申请)\s*([A-Za-z\u4e00-\u9fa5·（）()]+?(?:大学|学院|学校|研究所))\s*(?:的)?\s*([A-Za-z\u4e00-\u9fa5·（）()]+?专业)/u
  const englishPattern = /(?:i\s+(?:want|plan|hope|would\s+like)\s+to\s+(?:apply\s+to|study\s+at|pursue)|apply\s+to)\s+(.+?(?:university|college|school|institute))\s+(?:for|to\s+study)\s+(.+?)(?:\s+major)?$/iu

  const chineseMatch = normalizedContent.match(chinesePattern)

  if (chineseMatch) {
    const [, targetSchool, targetMajor] = chineseMatch

    return {
      targetSchool: targetSchool.trim(),
      targetMajor: targetMajor.trim(),
    }
  }

  const englishMatch = normalizedContent.match(englishPattern)

  if (englishMatch) {
    const [, targetSchool, targetMajor] = englishMatch

    return {
      targetSchool: targetSchool.trim(),
      targetMajor: targetMajor.trim(),
    }
  }

  return null
}

function splitPlanSubjectsInput(value: string): string[] {
  return value
    .split(/[、,，\n]/)
    .map((item) => item.trim())
    .filter(Boolean)
}

function normalizePlanSuggestionForCompare(planSuggestion: PlanSuggestion) {
  return {
    targetSchool: planSuggestion.targetSchool.trim(),
    targetMajor: planSuggestion.targetMajor.trim(),
    currentProgress: normalizeMotto(planSuggestion.currentProgress),
    dailyHours: Number(planSuggestion.dailyHours) || 0,
    examDate: planSuggestion.examDate.trim(),
    examSubjects: splitPlanSubjectsInput(planSuggestion.examSubjects.join('、')),
  }
}

function buildPlanRegenerationPrompt(planSuggestion: PlanSuggestion, locale: Locale): string {
  const subjects = planSuggestion.examSubjects.join(locale === 'en' ? ', ' : '、')
  if (locale === 'en') {
    return [
      'Please regenerate the study plan suggestion strictly based on these confirmed parameters and override any previous defaults or stored values:',
      `Target school: ${planSuggestion.targetSchool}`,
      `Target major: ${planSuggestion.targetMajor}`,
      `Exam subjects: ${subjects}`,
      `Daily hours: ${planSuggestion.dailyHours}`,
      `Exam date: ${planSuggestion.examDate}`,
      `Motto: ${normalizeMotto(planSuggestion.currentProgress)}`,
      'Return a complete study plan suggestion with global plan, stages, upcoming weeks, and progressive daily plans inside each week.',
    ].join('\n')
  }

  return [
    '请严格基于以下已确认参数，重新生成一版学习规划建议，并覆盖之前的默认值或历史资料：',
    `目标院校：${planSuggestion.targetSchool}`,
    `目标专业：${planSuggestion.targetMajor}`,
    `考试科目：${subjects}`,
    `每日时长：${planSuggestion.dailyHours}小时`,
    `考试日期：${planSuggestion.examDate}`,
    `座右铭：${normalizeMotto(planSuggestion.currentProgress)}`,
      '请返回完整的学习规划建议，包含全局计划、阶段安排、未来四周，以及每周内递进的日计划。每周任务按实际情况安排 2 到 4 个即可。周计划偏概述，写清本周推进目标、范围和预期完成状态；日计划偏落实，体现一周内由启动、推进、巩固到回收的节奏，但不要写成机械模板，也不要使用“围绕当前重点推进”“稳定推进”“明确知识点边界”这类空泛表述。不同周的日计划必须跟随各自周目标变化，不能每一周都重复同一套安排。',
  ].join('\n')
}

function mergeAssistantMessage(
  assistantMessage: ChatMessage,
  structuredPayload?: ChatMessage['structuredPayload'],
): ChatMessage {
  return {
    ...assistantMessage,
    structuredPayload: structuredPayload ?? assistantMessage.structuredPayload,
  }
}

function persistCandidateProfileLocally(candidateProfile: Partial<UserProfile>): void {
  const storageKey = getScopedStorageKey(USER_PROFILE_KEY)
  const storedProfile = readStorage<Partial<UserProfile>>(storageKey, {})

  writeStorage(storageKey, {
    ...storedProfile,
    ...candidateProfile,
  })
}

function readStoredCandidateProfile(): CandidateProfile | undefined {
  const storedProfile = readStorage<Partial<UserProfile>>(getScopedStorageKey(USER_PROFILE_KEY), {})
  if (!storedProfile.targetSchool && !storedProfile.targetMajor && (!storedProfile.examSubjects || storedProfile.examSubjects.length === 0)) {
    return undefined
  }

  return {
    targetSchool: storedProfile.targetSchool,
    targetMajor: storedProfile.targetMajor,
    examSubjects: storedProfile.examSubjects,
  }
}

interface ChatPageProps {
  locale: Locale
  onLocaleChange: (locale: Locale) => void
  onLogout: () => void
}

export function ChatPage({ locale, onLocaleChange, onLogout }: ChatPageProps) {
  const t = getCopy(locale)
  const navigate = useNavigate()
  const [chatData, setChatData] = useState<ChatData>({ sessions: [], activeSessionId: null })
  const [inputValue, setInputValue] = useState('')
  const [isStreaming, setIsStreaming] = useState(false)
  const [sidebarOpen, setSidebarOpen] = useState(false)
  const [isLoadingSessions, setIsLoadingSessions] = useState(true)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [syncMessage, setSyncMessage] = useState<string | null>(null)
  const [syncingMessageId, setSyncingMessageId] = useState<string | null>(null)
  const [importingMessageId, setImportingMessageId] = useState<string | null>(null)
  const abortControllerRef = useRef<AbortController | null>(null)
  const messagesEndRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLTextAreaElement>(null)

  const activeSession = chatData.sessions.find((s) => s.id === chatData.activeSessionId) ?? null

  useEffect(() => {
    let cancelled = false

    const loadSessions = async () => {
      setIsLoadingSessions(true)
      setErrorMessage(null)
      setSyncMessage(null)

      try {
          const sessions = await getChatSessionsByScene('general')
        if (cancelled) {
          return
        }

        setChatData((prev) => ({
          sessions,
          activeSessionId:
            prev.activeSessionId !== null && sessions.some((session) => session.id === prev.activeSessionId)
              ? prev.activeSessionId
              : sessions[0]?.id ?? null,
        }))
      } catch (error: unknown) {
        if (!cancelled) {
          setErrorMessage(
            error instanceof Error
              ? error.message
              : locale === 'en'
                ? 'Failed to load chat sessions'
                : '会话加载失败',
          )
        }
      } finally {
        if (!cancelled) {
          setIsLoadingSessions(false)
        }
      }
    }

    void loadSessions()

    return () => {
      cancelled = true
    }
  }, [locale])

  useEffect(() => {
    if (!activeSession || activeSession.messagesLoaded) {
      return
    }

    let cancelled = false

    const loadMessages = async () => {
      try {
        const messages = await getChatSessionMessagesByScene(activeSession.id, 'general')
        if (cancelled) {
          return
        }

        setChatData((prev) => ({
          ...prev,
          sessions: prev.sessions.map((session) => {
            if (session.id !== activeSession.id) {
              return session
            }

            if (session.messagesLoaded || session.messages.length > 0) {
              return {
                ...session,
                messagesLoaded: true,
              }
            }

            return {
              ...session,
              messages,
              messagesLoaded: true,
            }
          }),
        }))
      } catch (error: unknown) {
        if (!cancelled) {
          setErrorMessage(
            error instanceof Error
              ? error.message
              : locale === 'en'
                ? 'Failed to load chat history'
                : '聊天记录加载失败',
          )
        }
      }
    }

    void loadMessages()

    return () => {
      cancelled = true
    }
  }, [activeSession, locale])

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' })
  }, [activeSession?.messages])

  useEffect(() => {
    return () => {
      abortControllerRef.current?.abort()
    }
  }, [])

  const createSession = useCallback(async () => {
    setChatData((prev) => ({
      ...prev,
      activeSessionId: null,
    }))
    setInputValue('')
    setErrorMessage(null)
    setSyncMessage(null)
    setSidebarOpen(false)
  }, [])

  const selectSession = useCallback((sessionId: string) => {
    setChatData((prev) => ({ ...prev, activeSessionId: sessionId }))
    setSidebarOpen(false)
  }, [])

  const deleteSession = useCallback(
    async (sessionId: string, e: React.MouseEvent) => {
      e.stopPropagation()

      if (isStreaming) {
        setErrorMessage(locale === 'en' ? 'Stop the current reply before deleting a chat' : '请先停止当前回复，再删除会话')
        return
      }

      try {
        await deleteChatSessionByScene(sessionId, 'general')
        setChatData((prev) => {
          const remaining = prev.sessions.filter((session) => session.id !== sessionId)
          const wasActive = prev.activeSessionId === sessionId

          if (!wasActive) {
            return {
              ...prev,
              sessions: remaining,
            }
          }

          const deletedIndex = prev.sessions.findIndex((session) => session.id === sessionId)
          const nextActiveSessionId = remaining[deletedIndex]?.id ?? remaining[remaining.length - 1]?.id ?? null

          return {
            sessions: remaining,
            activeSessionId: nextActiveSessionId,
          }
        })
        setErrorMessage(null)
      } catch (error: unknown) {
        setErrorMessage(
          error instanceof Error
            ? error.message
            : locale === 'en'
              ? 'Failed to delete chat session'
              : '删除会话失败',
        )
      }
    },
    [isStreaming, locale],
  )

  const syncCandidateProfile = useCallback(
    async (candidateProfile: CandidateProfile, syncingId?: string) => {
      if (!hasSyncableCandidateProfile(candidateProfile)) {
        return
      }

      const payload = getSyncPayload(candidateProfile)
      const storedCandidateProfile = readStoredCandidateProfile()
      const targetSchool = payload.targetSchool ?? storedCandidateProfile?.targetSchool
      const targetMajor = payload.targetMajor ?? storedCandidateProfile?.targetMajor
      const examSubjects = payload.examSubjects && payload.examSubjects.length > 0
        ? payload.examSubjects
        : storedCandidateProfile?.examSubjects

      if (!targetSchool && !targetMajor && (!examSubjects || examSubjects.length === 0)) {
        return
      }

      setSyncingMessageId(syncingId ?? null)
      setErrorMessage(null)
      setSyncMessage(null)

      try {
        await confirmStudyPlanTarget({
          targetSchool: targetSchool ?? '',
          targetMajor: targetMajor ?? '',
          examSubjects,
        })
        persistCandidateProfileLocally({ targetSchool, targetMajor, examSubjects })
        setSyncMessage(t.chat.syncProfileSuccess)
      } catch (error: unknown) {
        persistCandidateProfileLocally({ targetSchool, targetMajor, examSubjects })
        setSyncMessage(t.chat.syncProfileFallback)
        setErrorMessage(
          error instanceof Error
            ? `${t.chat.syncProfileFailure} ${error.message}`
            : t.chat.syncProfileFailure,
        )
      } finally {
        setSyncingMessageId(null)
      }
    },
    [t.chat.syncProfileFailure, t.chat.syncProfileFallback, t.chat.syncProfileSuccess],
  )

  const sendMessage = useCallback(
    async (content: string) => {
      if (!content.trim() || isStreaming) {
        return
      }

      const trimmedContent = content.trim()
      const explicitTargetIntent = parseExplicitTargetIntent(trimmedContent)
      const explicitDailyHours = parseDailyHoursIntent(trimmedContent)
      let sessionId = chatData.activeSessionId
      const localTimestamp = Date.now()
      const optimisticUserMessage: ChatMessage = {
        id: createLocalMessageId('user'),
        role: 'user',
        content: trimmedContent,
        timestamp: localTimestamp,
        status: 'completed',
      }
      const optimisticAssistantMessage: ChatMessage = {
        id: createLocalMessageId('assistant'),
        role: 'assistant',
        content: '',
        timestamp: localTimestamp,
        status: 'pending',
      }

      try {
        if (!sessionId) {
          const newSession = await createChatSessionByScene('general', trimmedContent)
          sessionId = newSession.id
          setChatData((prev) => ({
            sessions: [
              {
                ...newSession,
                messagesLoaded: true,
                messages: [optimisticUserMessage, optimisticAssistantMessage],
              },
              ...prev.sessions,
            ],
            activeSessionId: newSession.id,
          }))
        } else {
          setChatData((prev) => ({
            ...prev,
            activeSessionId: sessionId,
            sessions: prev.sessions.map((session) =>
              session.id === sessionId
                ? {
                    ...session,
                    updatedAt: localTimestamp,
                    messagesLoaded: true,
                    messages: [...session.messages, optimisticUserMessage, optimisticAssistantMessage],
                  }
                : session,
            ),
          }))
        }

        if (!sessionId) {
          throw new Error(locale === 'en' ? 'Missing chat session' : '会话不存在')
        }

        setInputValue('')
        setIsStreaming(true)
        setErrorMessage(null)
        setSyncMessage(null)

      const abortController = new AbortController()
      abortControllerRef.current = abortController

      const storedCandidateProfile = readStoredCandidateProfile()
      const profileHint = explicitTargetIntent ?? storedCandidateProfile

      console.info('[chat] sendMessage', {
        content: trimmedContent,
        explicitTargetIntent,
        explicitDailyHours,
        storedCandidateProfile,
        profileHint,
      })

      for await (const event of streamChatSessionMessage(sessionId, trimmedContent, {
          signal: abortController.signal,
          scene: 'general',
          profileHint,
        })) {
          if (event.type === 'start') {
            const normalizedStructuredPayload = applyPlanSuggestionOverrides(event.structuredPayload, {
              dailyHours: explicitDailyHours ?? undefined,
            })
            console.info('[chat] stream start payload', {
              sessionId,
              structuredPayload: normalizedStructuredPayload,
            })
            setChatData((prev) => ({
              ...prev,
              activeSessionId: sessionId,
              sessions: prev.sessions.map((session) => {
                if (session.id !== sessionId) {
                  return session
                }

                const hasUserMessage = session.messages.some(
                  (message) => message.id === event.userMessage.id,
                )
                const hasAssistantMessage = session.messages.some(
                  (message) => message.id === event.assistantMessage.id,
                )
                const normalizedMessages = session.messages.map((message) => {
                  if (message.id === optimisticUserMessage.id) {
                    return event.userMessage
                  }

                  if (message.id === optimisticAssistantMessage.id) {
                    return mergeAssistantMessage(event.assistantMessage, normalizedStructuredPayload)
                  }

                  return message
                })
                const normalizedHasUserMessage = normalizedMessages.some(
                  (message) => message.id === event.userMessage.id,
                )
                const normalizedHasAssistantMessage = normalizedMessages.some(
                  (message) => message.id === event.assistantMessage.id,
                )

                return {
                  ...session,
                  title:
                    session.messages.length === 0
                      ? trimmedContent.slice(0, 20)
                      : session.title,
                  updatedAt: event.assistantMessage.timestamp,
                  messagesLoaded: true,
                  messages: [
                    ...normalizedMessages,
                    ...(hasUserMessage || normalizedHasUserMessage ? [] : [event.userMessage]),
                    ...(hasAssistantMessage || normalizedHasAssistantMessage ? [] : [event.assistantMessage]),
                  ],
                }
              }),
            }))
            continue
          }

          if (event.type === 'chunk') {
            setChatData((prev) => ({
              ...prev,
              sessions: prev.sessions.map((session) =>
                session.id === sessionId
                  ? {
                      ...session,
                      messages: session.messages.map((message) =>
                        message.id === event.assistantMessageId || message.id === optimisticAssistantMessage.id
                          ? {
                              ...message,
                              content: `${message.content}${event.content}`,
                              status: 'pending',
                            }
                          : message,
                      ),
                    }
                  : session,
              ),
            }))
            continue
          }

          if (event.type === 'complete') {
            const normalizedStructuredPayload = applyPlanSuggestionOverrides(event.structuredPayload, {
              dailyHours: explicitDailyHours ?? undefined,
            })
            console.info('[chat] stream complete payload', {
              sessionId,
              structuredPayload: normalizedStructuredPayload,
            })
            if (normalizedStructuredPayload?.reviewSummary) {
              const today = new Date()
              const todayKey = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`
              try {
                await createCheckIn(todayKey)
              } catch {
                // keep review success even if dashboard check-in sync fails
              } finally {
                markTodayCheckIn()
              }
            }

            setChatData((prev) => ({
              ...prev,
              sessions: prev.sessions.map((session) =>
                session.id === sessionId
                  ? {
                      ...session,
                      updatedAt: event.assistantMessage.timestamp,
                      messages: session.messages.map((message) =>
                        message.id === event.assistantMessage.id || message.id === optimisticAssistantMessage.id
                          ? mergeAssistantMessage(event.assistantMessage, normalizedStructuredPayload)
                          : message,
                      ),
                    }
                  : session,
                ),
            }))

            continue
          }

          setChatData((prev) => ({
            ...prev,
            sessions: prev.sessions.map((session) =>
              session.id === sessionId
                ? {
                    ...session,
                    updatedAt: event.assistantMessage.timestamp,
                    messages: session.messages.map((message) =>
                      message.id === event.assistantMessage.id || message.id === optimisticAssistantMessage.id
                        ? mergeAssistantMessage(event.assistantMessage, event.structuredPayload)
                        : message,
                    ),
                  }
                : session,
            ),
          }))
          setErrorMessage(event.message)
        }
      } catch (error: unknown) {
        if (error instanceof Error && error.name === 'AbortError') {
          setErrorMessage(locale === 'en' ? 'Streaming stopped' : '已停止生成')
        } else {
          setErrorMessage(
            error instanceof Error
              ? error.message
              : locale === 'en'
                ? 'Failed to send message'
                : '发送消息失败',
          )
        }
      } finally {
        abortControllerRef.current = null
        setIsStreaming(false)
      }
    },
    [chatData.activeSessionId, isStreaming, locale, syncCandidateProfile],
  )

  const handleSyncCandidateProfile = useCallback(
    async (message: ChatMessage) => {
      const candidateProfile = message.structuredPayload?.candidateProfile

      if (!hasSyncableCandidateProfile(candidateProfile)) {
        return
      }

      console.info('[chat] sync candidate profile click', {
        messageId: message.id,
        candidateProfile,
      })

      await syncCandidateProfile(candidateProfile, message.id)
    },
    [syncCandidateProfile],
  )

  const handleImportPlanSuggestion = useCallback(
    async (message: ChatMessage) => {
      const planSuggestion = message.structuredPayload?.planSuggestion
      if (!planSuggestion) {
        return
      }

      console.info('[chat] import plan suggestion click', {
        messageId: message.id,
        planSuggestion,
      })

      setImportingMessageId(message.id)
      setErrorMessage(null)
      setSyncMessage(null)

      try {
        await importStudyPlanSuggestion(planSuggestion)
        persistCandidateProfileLocally({
          targetSchool: planSuggestion.targetSchool,
          targetMajor: planSuggestion.targetMajor,
          examSubjects: planSuggestion.examSubjects,
        })
        setSyncMessage(locale === 'en' ? 'Plan suggestion imported to Study Plan.' : '学习规划建议已写入学习规划页面。')
        navigate('/study-plan')
      } catch (error: unknown) {
        setErrorMessage(
          error instanceof Error
            ? error.message
            : locale === 'en'
              ? 'Failed to import study plan suggestion'
              : '写入学习规划失败',
        )
      } finally {
        setImportingMessageId(null)
      }
    },
    [locale, navigate],
  )

  const handleRefinePlanSuggestion = useCallback(
    (message: ChatMessage) => {
      const planSuggestion = message.structuredPayload?.planSuggestion
      if (!planSuggestion) {
        return
      }

      setInputValue(
        locale === 'en'
          ? `Please refine this study plan suggestion for ${planSuggestion.targetSchool} ${planSuggestion.targetMajor}. I want to keep the overall direction but adjust the stages and next weeks.`
          : `请继续帮我修改这份学习规划建议，目标是${planSuggestion.targetSchool}${planSuggestion.targetMajor}，保留整体方向，但把阶段安排和未来几周再细化调整。`,
      )
      inputRef.current?.focus()
    },
    [locale],
  )

  const handleConfirmPlanParameters = useCallback(
    async (planSuggestion: PlanSuggestion) => {
      console.info('[chat] confirm plan parameters', planSuggestion)
      await sendMessage(buildPlanRegenerationPrompt(planSuggestion, locale))
    },
    [locale, sendMessage],
  )

  const stopStreaming = useCallback(() => {
    abortControllerRef.current?.abort()
  }, [])

  const handleKeyDown = useCallback(
    (e: React.KeyboardEvent) => {
      if (e.key === 'Enter' && !e.shiftKey) {
        e.preventDefault()
        sendMessage(inputValue)
      }
    },
    [sendMessage, inputValue],
  )

  const handleQuickQuestion = useCallback(
    (question: string) => {
      sendMessage(question)
    },
    [sendMessage],
  )

  return (
    <div className="h-screen flex flex-col overflow-hidden">
      <PageHeader locale={locale} onLocaleChange={onLocaleChange} onLogout={onLogout} />

      <div className="flex-1 flex overflow-hidden min-h-0">
        {/* Mobile overlay */}
        <AnimatePresence>
          {sidebarOpen && (
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              className="fixed inset-0 bg-black/50 z-30 lg:hidden"
              onClick={() => setSidebarOpen(false)}
            />
          )}
        </AnimatePresence>

        {/* Session sidebar */}
        <aside
          className={`fixed inset-y-0 left-0 z-40 w-72 bg-card border-r border-border/50 flex flex-col transform transition-transform duration-300 lg:relative lg:inset-auto lg:h-full lg:translate-x-0 ${
            sidebarOpen ? 'translate-x-0' : '-translate-x-full'
          } lg:z-0 lg:w-64`}
        >
          <div className="p-4 flex items-center justify-between lg:hidden">
            <span className="font-semibold text-sm">{t.chat.title}</span>
            <button
              onClick={() => setSidebarOpen(false)}
              className="text-muted-foreground hover:text-foreground text-sm"
            >
              ✕
            </button>
          </div>

          <div className="p-4 pt-0 lg:p-4">
            <button
              onClick={createSession}
              className="w-full flex items-center justify-center gap-2 px-4 py-2.5 bg-primary text-primary-foreground rounded-xl text-sm font-medium hover:opacity-90 transition-opacity cursor-pointer"
            >
              <Plus className="size-4" />
              {t.chat.newChat}
            </button>
          </div>

          <div className="flex-1 overflow-y-auto custom-scrollbar px-2">
            {chatData.sessions.map((session) => (
              <div
                key={session.id}
                className={`mb-1 flex items-center gap-1 rounded-xl transition-colors group ${
                  session.id === chatData.activeSessionId
                    ? 'bg-primary text-primary-foreground'
                    : 'hover:bg-secondary'
                }`}
              >
                <motion.button
                  whileTap={{ scale: 0.98 }}
                  onClick={() => selectSession(session.id)}
                  className="min-w-0 flex-1 px-3 py-2.5 text-left"
                >
                  <div className="min-w-0">
                    <p className="text-sm font-medium truncate">{session.title}</p>
                    <p
                      className={`text-xs mt-0.5 truncate ${
                        session.id === chatData.activeSessionId
                          ? 'opacity-60'
                          : 'text-muted-foreground'
                      }`}
                    >
                      {relativeTime(session.updatedAt, locale)}
                    </p>
                  </div>
                </motion.button>
                <button
                  type="button"
                  onClick={(e) => deleteSession(session.id, e)}
                  disabled={isStreaming}
                  title={t.chat.deleteChat}
                  aria-label={t.chat.deleteChat}
                  className={`mr-2 flex-shrink-0 rounded-lg p-1 transition-colors cursor-pointer ${
                    session.id === chatData.activeSessionId
                      ? 'text-primary-foreground opacity-0 group-hover:opacity-100 hover:bg-primary-foreground/20'
                      : 'text-muted-foreground opacity-0 group-hover:opacity-100 hover:bg-destructive/10 hover:text-destructive'
                  } ${isStreaming ? 'pointer-events-none opacity-40' : ''}`}
                >
                  <Trash2 className="size-3.5" />
                </button>
              </div>
            ))}
          </div>
        </aside>

        {/* Chat main area */}
        <div className="flex-1 flex flex-col min-w-0 min-h-0 bg-background">
          {/* Mobile menu button */}
          <div className="lg:hidden p-3 border-b border-border/50">
            <button
              onClick={() => setSidebarOpen(true)}
              className="flex items-center gap-2 text-sm text-muted-foreground hover:text-foreground"
            >
              <Menu className="size-4" />
              {activeSession
                ? activeSession.title
                : t.chat.newChat}
            </button>
          </div>

          {/* Messages area */}
          <div className="flex-1 min-h-0 overflow-y-auto custom-scrollbar p-4 md:p-8 pb-28 md:pb-32">
            {isLoadingSessions && (
              <div className="max-w-3xl mx-auto mb-4 rounded-2xl border border-border/50 bg-card px-4 py-3 text-sm text-muted-foreground">
                {locale === 'en' ? 'Loading chat sessions...' : '正在加载会话...'}
              </div>
            )}
            {errorMessage && (
              <div className="max-w-3xl mx-auto mb-4 rounded-2xl border border-destructive/30 bg-destructive/5 px-4 py-3 text-sm text-destructive">
                {errorMessage}
              </div>
            )}
            {syncMessage && (
              <div className="max-w-3xl mx-auto mb-4 rounded-2xl border border-emerald-500/30 bg-emerald-500/5 px-4 py-3 text-sm text-emerald-600">
                {syncMessage}
              </div>
            )}
            {!activeSession ? (
              <WelcomeScreen
                locale={locale}
                onQuickQuestion={handleQuickQuestion}
              />
            ) : (
              <div className="max-w-3xl mx-auto space-y-4">
                {activeSession.messages.map((message) => (
                  <MessageBubble
                    key={message.id}
                    message={message}
                    locale={locale}
                    onSyncCandidateProfile={handleSyncCandidateProfile}
                    isSyncing={syncingMessageId === message.id}
                    onImportPlanSuggestion={handleImportPlanSuggestion}
                    onConfirmPlanParameters={handleConfirmPlanParameters}
                    onRefinePlanSuggestion={handleRefinePlanSuggestion}
                    isImporting={importingMessageId === message.id}
                  />
                ))}
                <div ref={messagesEndRef} />
              </div>
            )}
          </div>

          {/* Input area */}
          <div className="shrink-0 border-t border-border/50 bg-background/95 backdrop-blur supports-[backdrop-filter]:bg-background/80 p-4">
            <div className="max-w-3xl mx-auto">
              <div className="flex items-end gap-2 bg-card rounded-2xl border border-border/50 shadow-elegant p-2">
                <textarea
                  ref={inputRef}
                  value={inputValue}
                  onChange={(e) => setInputValue(e.target.value)}
                  onKeyDown={handleKeyDown}
                  placeholder={t.chat.placeholder}
                  rows={1}
                  className="flex-1 resize-none bg-transparent px-3 py-2 text-sm outline-none max-h-32 min-h-[36px]"
                  style={{
                    height: 'auto',
                    overflow: 'hidden',
                  }}
                  onInput={(e) => {
                    const el = e.currentTarget
                    el.style.height = 'auto'
                    el.style.height = `${Math.min(el.scrollHeight, 128)}px`
                  }}
                />
                <button
                  onClick={() => {
                    if (isStreaming) {
                      stopStreaming()
                    } else {
                      sendMessage(inputValue)
                    }
                  }}
                  disabled={!isStreaming && !inputValue.trim()}
                  className={`flex-shrink-0 p-2.5 rounded-xl transition-all cursor-pointer ${
                    isStreaming
                      ? 'bg-destructive text-destructive-foreground hover:opacity-90'
                      : inputValue.trim()
                        ? 'bg-primary text-primary-foreground hover:opacity-90'
                        : 'bg-secondary text-muted-foreground cursor-not-allowed'
                  }`}
                  title={isStreaming ? t.chat.stop : t.chat.send}
                >
                  {isStreaming ? (
                    <Square className="size-4" />
                  ) : (
                    <SendHorizonal className="size-4" />
                  )}
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}

function WelcomeScreen({
  locale,
  onQuickQuestion,
}: {
  locale: Locale
  onQuickQuestion: (q: string) => void
}) {
  const t = getCopy(locale)
  return (
    <motion.div
      initial={{ opacity: 0, y: 20 }}
      animate={{ opacity: 1, y: 0 }}
      className="flex flex-col items-center justify-center h-full max-w-md mx-auto text-center"
    >
      <div className="w-16 h-16 rounded-2xl bg-primary/10 flex items-center justify-center mb-6">
        <Sparkles className="size-8 text-primary" />
      </div>
      <h2 className="text-xl font-semibold tracking-tight mb-2">
        {t.chat.emptyTitle}
      </h2>
      <p className="text-sm text-muted-foreground mb-8">
        {t.chat.emptySubtitle}
      </p>
      <div className="w-full space-y-2">
        {t.chat.quickQuestions.map((q) => (
          <motion.button
            key={q}
            whileHover={{ scale: 1.02 }}
            whileTap={{ scale: 0.98 }}
            onClick={() => onQuickQuestion(q)}
            className="w-full text-left px-4 py-3 bg-card rounded-xl border border-border/50 shadow-elegant text-sm hover:bg-secondary transition-colors cursor-pointer"
          >
            {q}
          </motion.button>
        ))}
      </div>
    </motion.div>
  )
}

function MessageBubble({
  message,
  locale,
  onSyncCandidateProfile,
  isSyncing,
  onImportPlanSuggestion,
  onConfirmPlanParameters,
  onRefinePlanSuggestion,
  isImporting,
}: {
  message: ChatMessage
  locale: Locale
  onSyncCandidateProfile: (message: ChatMessage) => void
  isSyncing: boolean
  onImportPlanSuggestion: (message: ChatMessage) => void
  onConfirmPlanParameters: (planSuggestion: PlanSuggestion) => Promise<void>
  onRefinePlanSuggestion: (message: ChatMessage) => void
  isImporting: boolean
}) {
  const t = getCopy(locale)
  const isUser = message.role === 'user'
  const showTypingCursor =
    !isUser &&
    message.status !== 'completed' &&
    !message.content.endsWith('\n') &&
    message.content.length > 0
  const candidateProfile = message.structuredPayload?.candidateProfile
  const planSuggestion = message.structuredPayload?.planSuggestion
  const reviewSummary = message.structuredPayload?.reviewSummary
  const canSyncProfile =
    !isUser &&
    message.status === 'completed' &&
    hasSyncableCandidateProfile(candidateProfile)
  const [candidateSubjectsInput, setCandidateSubjectsInput] = useState(candidateProfile?.examSubjects?.join(locale === 'en' ? ', ' : '、') ?? '')
  const candidateSubjects = candidateSubjectsInput
    .split(/[、,，\n]/)
    .map((item) => item.trim())
    .filter(Boolean)
  const hasPlanSuggestion = !isUser && message.status === 'completed' && planSuggestion !== undefined
  const hasReviewSummary = !isUser && message.status === 'completed' && reviewSummary !== undefined
  const [planTargetSchoolInput, setPlanTargetSchoolInput] = useState(planSuggestion?.targetSchool ?? '')
  const [planTargetMajorInput, setPlanTargetMajorInput] = useState(planSuggestion?.targetMajor ?? '')
  const [planCurrentProgressInput, setPlanCurrentProgressInput] = useState(normalizeMotto(planSuggestion?.currentProgress))
  const [planDailyHoursInput, setPlanDailyHoursInput] = useState(planSuggestion?.dailyHours ? String(planSuggestion.dailyHours) : '')
  const [planExamDateInput, setPlanExamDateInput] = useState(planSuggestion?.examDate ?? '')
  const [planSubjectsInput, setPlanSubjectsInput] = useState(planSuggestion?.examSubjects?.join(locale === 'en' ? ', ' : '、') ?? '')
  const [isPlanParamsConfirmed, setIsPlanParamsConfirmed] = useState(false)
  const [isConfirmingPlan, setIsConfirmingPlan] = useState(false)

  useEffect(() => {
    setCandidateSubjectsInput(candidateProfile?.examSubjects?.join(locale === 'en' ? ', ' : '、') ?? '')
  }, [candidateProfile, locale, message.id])

  useEffect(() => {
    setPlanTargetSchoolInput(planSuggestion?.targetSchool ?? '')
    setPlanTargetMajorInput(planSuggestion?.targetMajor ?? '')
    setPlanCurrentProgressInput(normalizeMotto(planSuggestion?.currentProgress))
    setPlanDailyHoursInput(planSuggestion?.dailyHours ? String(planSuggestion.dailyHours) : '')
    setPlanExamDateInput(planSuggestion?.examDate ?? '')
    setPlanSubjectsInput(planSuggestion?.examSubjects?.join(locale === 'en' ? ', ' : '、') ?? '')
    setIsPlanParamsConfirmed(false)
  }, [locale, message.id, planSuggestion])

  useEffect(() => {
    if (!isUser && message.status === 'completed') {
      console.info('[chat] message render payload', {
        messageId: message.id,
        status: message.status,
        candidateProfile: message.structuredPayload?.candidateProfile,
        planSuggestion: message.structuredPayload?.planSuggestion,
        reviewSummary: message.structuredPayload?.reviewSummary,
      })
    }
  }, [isUser, message.id, message.status, message.structuredPayload])

  const planDraftSubjects = splitPlanSubjectsInput(planSubjectsInput)
  const normalizedOriginalPlan = planSuggestion ? normalizePlanSuggestionForCompare(planSuggestion) : null
  const normalizedDraftPlan = planSuggestion
    ? {
        targetSchool: planTargetSchoolInput.trim(),
        targetMajor: planTargetMajorInput.trim(),
        currentProgress: planCurrentProgressInput.trim(),
        dailyHours: Number(planDailyHoursInput) || 0,
        examDate: planExamDateInput.trim(),
        examSubjects: planDraftSubjects,
      }
    : null
  const isPlanDraftValid = Boolean(
    normalizedDraftPlan
    && normalizedDraftPlan.targetSchool
    && normalizedDraftPlan.targetMajor
    && normalizedDraftPlan.currentProgress
    && normalizedDraftPlan.dailyHours > 0
    && normalizedDraftPlan.examDate
    && normalizedDraftPlan.examSubjects.length > 0,
  )
  const isPlanDraftDirty = Boolean(
    normalizedDraftPlan
    && normalizedOriginalPlan
    && (
      normalizedDraftPlan.targetSchool !== normalizedOriginalPlan.targetSchool
      || normalizedDraftPlan.targetMajor !== normalizedOriginalPlan.targetMajor
      || normalizedDraftPlan.currentProgress !== normalizedOriginalPlan.currentProgress
      || normalizedDraftPlan.dailyHours !== normalizedOriginalPlan.dailyHours
      || normalizedDraftPlan.examDate !== normalizedOriginalPlan.examDate
      || normalizedDraftPlan.examSubjects.join('|') !== normalizedOriginalPlan.examSubjects.join('|')
    ),
  )

  return (
    <motion.div
      initial={{ opacity: 0, y: 10 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.3 }}
      className={`flex gap-2 ${isUser ? 'justify-end' : 'justify-start'}`}
    >
      {!isUser && (
        <div className="flex-shrink-0 w-7 h-7 rounded-lg bg-primary/10 flex items-center justify-center mt-1">
          <Bot className="size-4 text-primary" />
        </div>
      )}
      <div
        className={`max-w-[80%] rounded-2xl px-4 py-3 ${
          isUser
            ? 'bg-primary text-primary-foreground rounded-br-md'
            : 'bg-secondary rounded-bl-md'
        }`}
      >
        {isUser ? (
          <p className="text-sm whitespace-pre-wrap leading-relaxed">
            {message.content}
          </p>
        ) : (
          <div className="space-y-3">
            <div className="markdown-content text-sm">
              <ReactMarkdown remarkPlugins={[remarkGfm]}>
                {message.content}
              </ReactMarkdown>
              {showTypingCursor && <span className="typing-cursor" />}
            </div>
            {canSyncProfile && candidateProfile && (
              <div className="rounded-2xl border border-border/60 bg-background/70 p-3 text-sm text-foreground shadow-sm">
                <div className="mb-2">
                  <p className="font-medium">{t.chat.candidateProfileTitle}</p>
                  <p className="mt-1 text-xs text-muted-foreground">
                    {t.chat.candidateProfileDescription}
                  </p>
                </div>
                <div className="mb-3 flex flex-wrap gap-2 text-[11px]">
                  {candidateProfile.targetSchool && (
                    <span className="rounded-full bg-secondary px-3 py-1 text-foreground/80">
                      {locale === 'en' ? 'Target School' : '目标院校'}
                      <span className="ml-1 font-medium text-foreground">{candidateProfile.targetSchool}</span>
                    </span>
                  )}
                  {candidateProfile.targetMajor && (
                    <span className="rounded-full bg-secondary px-3 py-1 text-foreground/80">
                      {locale === 'en' ? 'Target Major' : '目标专业'}
                      <span className="ml-1 font-medium text-foreground">{candidateProfile.targetMajor}</span>
                    </span>
                  )}
                  {candidateSubjects.map((subject) => (
                    <span key={subject} className="rounded-full bg-secondary px-3 py-1 text-foreground/80">
                      {subject}
                    </span>
                  ))}
                </div>
                <input
                  value={candidateSubjectsInput}
                  onChange={(e) => setCandidateSubjectsInput(e.target.value)}
                  placeholder={locale === 'en' ? 'Confirm exam subjects, e.g. English, Math, 408' : '补充考试科目，例如：英语、数学、408'}
                  className="mb-3 w-full rounded-xl bg-secondary px-3 py-2 text-xs outline-none"
                />
                <button
                  type="button"
                  onClick={(event) => {
                    event.preventDefault()
                    event.stopPropagation()
                    console.info('[chat] candidate profile submit payload', {
                      messageId: message.id,
                      candidateSubjectsInput,
                      candidateSubjects,
                    })

                    onSyncCandidateProfile({
                      ...message,
                      structuredPayload: {
                        ...message.structuredPayload,
                        candidateProfile: {
                          ...candidateProfile,
                          examSubjects: candidateSubjects,
                        },
                      },
                    })
                  }}
                  disabled={isSyncing}
                  aria-disabled={isSyncing}
                  className={`rounded-xl px-3 py-2 text-xs font-medium transition-colors ${
                    isSyncing
                      ? 'cursor-not-allowed bg-secondary text-muted-foreground'
                      : 'cursor-pointer bg-primary text-primary-foreground hover:opacity-90'
                  }`}
                >
                  {isSyncing ? t.chat.syncingProfile : t.chat.syncProfile}
                </button>
              </div>
            )}
            {hasPlanSuggestion && planSuggestion && (
              <div className="rounded-2xl border border-border/60 bg-background/70 p-3 text-sm text-foreground shadow-sm">
                <div className="mb-2">
                  <p className="font-medium">{t.chat.planSuggestionTitle}</p>
                  <p className="mt-1 text-xs text-muted-foreground">{t.chat.planSuggestionDescription}</p>
                </div>
                <div className="mb-3 rounded-2xl border border-amber-500/20 bg-amber-500/5 p-3 text-xs text-muted-foreground">
                  <p className="font-medium text-foreground">{locale === 'en' ? 'Confirm plan parameters first' : '先确认计划参数'}</p>
                  <p className="mt-1">
                    {locale === 'en'
                      ? 'Before using or importing this plan, confirm these fields. If you change any value, the system will regenerate the plan with the new parameters instead of old defaults.'
                      : '在查看或写入这份计划前，请先确认这些关键字段。若你修改了任一项，系统会按新参数重新生成，避免继续沿用旧默认值。'}
                  </p>
                  <div className="mt-3 grid gap-2 md:grid-cols-2">
                    <input value={planTargetSchoolInput} onChange={(e) => setPlanTargetSchoolInput(e.target.value)} placeholder={locale === 'en' ? 'Target school' : '目标院校'} className="rounded-xl bg-secondary px-3 py-2 text-xs outline-none" />
                    <input value={planTargetMajorInput} onChange={(e) => setPlanTargetMajorInput(e.target.value)} placeholder={locale === 'en' ? 'Target major' : '目标专业'} className="rounded-xl bg-secondary px-3 py-2 text-xs outline-none" />
                    <input value={planDailyHoursInput} onChange={(e) => setPlanDailyHoursInput(e.target.value)} placeholder={locale === 'en' ? 'Daily hours' : '每日时长'} className="rounded-xl bg-secondary px-3 py-2 text-xs outline-none" inputMode="numeric" />
                    <input value={planExamDateInput} onChange={(e) => setPlanExamDateInput(e.target.value)} type="date" className="rounded-xl bg-secondary px-3 py-2 text-xs outline-none" />
                    <input value={planSubjectsInput} onChange={(e) => setPlanSubjectsInput(e.target.value)} placeholder={locale === 'en' ? 'Exam subjects' : '考试科目'} className="rounded-xl bg-secondary px-3 py-2 text-xs outline-none md:col-span-2" />
                    <textarea value={planCurrentProgressInput} onChange={(e) => setPlanCurrentProgressInput(e.target.value)} placeholder={locale === 'en' ? 'Motto or note' : '座右铭或备注'} rows={3} className="rounded-xl bg-secondary px-3 py-2 text-xs outline-none md:col-span-2" />
                  </div>
                  <div className="mt-3 flex flex-wrap gap-2">
                    <button
                      type="button"
                      disabled={!isPlanDraftValid || isConfirmingPlan}
                      onClick={async () => {
                        if (!normalizedDraftPlan || !isPlanDraftValid) {
                          return
                        }

                        if (isPlanDraftDirty) {
                          setIsConfirmingPlan(true)
                          try {
                            await onConfirmPlanParameters({
                              ...planSuggestion,
                              targetSchool: normalizedDraftPlan.targetSchool,
                              targetMajor: normalizedDraftPlan.targetMajor,
                              currentProgress: normalizedDraftPlan.currentProgress,
                              dailyHours: normalizedDraftPlan.dailyHours,
                              examDate: normalizedDraftPlan.examDate,
                              examSubjects: normalizedDraftPlan.examSubjects,
                            })
                          } finally {
                            setIsConfirmingPlan(false)
                          }
                          return
                        }

                        setIsPlanParamsConfirmed(true)
                      }}
                      className={`rounded-xl px-3 py-2 text-xs font-medium transition-colors ${
                        !isPlanDraftValid || isConfirmingPlan
                          ? 'cursor-not-allowed bg-secondary text-muted-foreground'
                          : 'bg-primary text-primary-foreground hover:opacity-90'
                      }`}
                    >
                      {isConfirmingPlan
                        ? (locale === 'en' ? 'Regenerating...' : '重新生成中...')
                        : isPlanDraftDirty
                          ? (locale === 'en' ? 'Regenerate with these params' : '按这些参数重新生成')
                          : (locale === 'en' ? 'Confirm and view plan' : '确认并查看计划')}
                    </button>
                    {!isPlanDraftDirty && (
                      <button
                        type="button"
                        onClick={() => setIsPlanParamsConfirmed((prev) => !prev)}
                        className="rounded-xl bg-secondary px-3 py-2 text-xs font-medium text-foreground hover:bg-secondary/80"
                      >
                        {isPlanParamsConfirmed
                          ? (locale === 'en' ? 'Hide details' : '收起计划详情')
                          : (locale === 'en' ? 'Use current values' : '使用当前值')}
                      </button>
                    )}
                  </div>
                </div>
                {isPlanParamsConfirmed && (
                  <>
                <div className="mb-3 flex flex-wrap gap-2 text-[11px]">
                  <span className="rounded-full bg-secondary px-3 py-1 text-foreground/80">{planSuggestion.targetSchool}</span>
                  <span className="rounded-full bg-secondary px-3 py-1 text-foreground/80">{planSuggestion.targetMajor}</span>
                  <span className="rounded-full bg-secondary px-3 py-1 text-foreground/80">{planSuggestion.dailyHours}{locale === 'en' ? 'h/day' : '小时/天'}</span>
                  <span className="rounded-full bg-secondary px-3 py-1 text-foreground/80">
                    {planSuggestion.examDate}
                  </span>
                  {planSuggestion.examSubjects.map((subject) => (
                    <span key={subject} className="rounded-full bg-secondary px-3 py-1 text-foreground/80">{subject}</span>
                  ))}
                </div>
                <div className="space-y-3 text-xs text-muted-foreground">
                  <div>
                    <p className="text-xs font-medium text-foreground">{t.chat.globalPlan}</p>
                    <div className="mt-2 space-y-2">
                      {planSuggestion.globalPlan.map((item) => (
                        <div key={item} className="flex gap-2 rounded-xl bg-secondary/50 px-3 py-2">
                          <span className="mt-0.5 text-primary">[ ]</span>
                          <p>{item}</p>
                        </div>
                      ))}
                    </div>
                  </div>
                  <div>
                    <p className="text-xs font-medium text-foreground">{locale === 'en' ? 'Suggested stages' : '建议阶段'}</p>
                    <div className="mt-2 space-y-2">
                      {planSuggestion.suggestedPhases.map((phase) => (
                        <div key={phase.title} className="rounded-xl bg-secondary/70 px-3 py-2">
                          <div className="flex items-center justify-between gap-2">
                            <p className="font-medium text-foreground">{phase.title}</p>
                            <span>{phase.startDate} - {phase.endDate}</span>
                          </div>
                          <p className="mt-1">{phase.goal}</p>
                          <div className="mt-2 space-y-1">
                            {phase.checklist.map((item) => <p key={item}>[ ] {item}</p>)}
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>
                  <div>
                    <p className="text-xs font-medium text-foreground">{t.chat.nextWeeks}</p>
                    <div className="mt-2 space-y-2">
                      {planSuggestion.futureWeeks.map((week) => (
                        <div key={week.title} className="rounded-xl bg-secondary/70 px-3 py-2">
                          <p className="font-medium text-foreground">{week.title}</p>
                          <p className="mt-1">{week.goal}</p>
                          <p className="mt-1">{week.focus}</p>
                          <div className="mt-2 space-y-1">
                            {week.tasks.map((task) => <p key={task}>[ ] {task}</p>)}
                          </div>
                          {week.dailyPlan && week.dailyPlan.length > 0 && (
                            <div className="mt-3 space-y-2 rounded-xl bg-background/60 p-2.5">
                              <p className="text-[11px] font-medium text-foreground">{locale === 'en' ? 'Daily progression' : '递进日计划'}</p>
                              {week.dailyPlan.map((day) => (
                                <div key={`${week.title}-${day.dayLabel}`} className="rounded-lg bg-background/80 px-2.5 py-2">
                                  <div className="flex items-center justify-between gap-2">
                                    <p className="font-medium text-foreground">{day.dayLabel}</p>
                                    <span>{day.focus}</span>
                                  </div>
                                  <div className="mt-1 space-y-1">
                                    {day.tasks.map((task) => <p key={`${day.dayLabel}-${task}`}>[ ] {task}</p>)}
                                  </div>
                                </div>
                              ))}
                            </div>
                          )}
                        </div>
                      ))}
                    </div>
                  </div>
                </div>
                <div className="mt-3 flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() => onImportPlanSuggestion(message)}
                    disabled={isImporting}
                    className={`rounded-xl px-3 py-2 text-xs font-medium transition-colors ${
                      isImporting
                        ? 'cursor-not-allowed bg-secondary text-muted-foreground'
                        : 'bg-primary text-primary-foreground hover:opacity-90'
                    }`}
                  >
                    {isImporting
                      ? (locale === 'en' ? 'Importing...' : '写入中...')
                      : (locale === 'en' ? 'Import to Study Plan' : '确认写入学习规划')}
                    </button>
                  <button
                    type="button"
                    onClick={() => onRefinePlanSuggestion(message)}
                    className="rounded-xl bg-secondary px-3 py-2 text-xs font-medium text-foreground hover:bg-secondary/80"
                  >
                    {locale === 'en' ? 'Continue editing' : '继续修改'}
                  </button>
                </div>
                  </>
                )}
              </div>
            )}
            {hasReviewSummary && reviewSummary && (
              <div className="rounded-2xl border border-border/60 bg-background/70 p-3 text-sm text-foreground shadow-sm">
                <div className="mb-2">
                  <p className="font-medium">{t.chat.reviewTitle}</p>
                  <p className="mt-1 text-xs text-muted-foreground">{t.chat.reviewDescription}</p>
                </div>
                <div className="grid gap-2 md:grid-cols-3">
                  {reviewSummary.dimensions.map((item) => (
                    <div key={item.title} className="rounded-xl bg-secondary/70 px-3 py-2 text-xs">
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-medium text-foreground">{item.title}</span>
                        <span className="text-primary">{item.score}</span>
                      </div>
                      <p className="mt-2 text-muted-foreground">{item.comment}</p>
                    </div>
                  ))}
                </div>
                <div className="mt-3 grid gap-3 md:grid-cols-3 text-xs text-muted-foreground">
                  <div>
                    <p className="font-medium text-foreground">{t.chat.strengths}</p>
                    {reviewSummary.strengths.map((item) => <p key={item} className="mt-1">- {item}</p>)}
                  </div>
                  <div>
                    <p className="font-medium text-foreground">{t.chat.risks}</p>
                    {reviewSummary.risks.map((item) => <p key={item} className="mt-1">- {item}</p>)}
                  </div>
                  <div>
                    <p className="font-medium text-foreground">{t.chat.nextSteps}</p>
                    {reviewSummary.nextSteps.map((item) => <p key={item} className="mt-1">- {item}</p>)}
                  </div>
                </div>
              </div>
            )}
          </div>
        )}
      </div>
    </motion.div>
  )
}
