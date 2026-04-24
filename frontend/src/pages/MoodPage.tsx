import { useEffect, useRef, useState, useMemo, useCallback } from 'react'
import { motion } from 'framer-motion'
import { gsap } from 'gsap'
import { Heart, TreePine, ChevronLeft, ChevronRight, SendHorizonal, Square } from 'lucide-react'
import { PageHeader } from '../components/PageHeader'
import { markTodayCheckIn } from '../lib/checkins'
import { type Locale } from '../lib/copy'
import { analyzeMoodMessage, createChatSessionByScene, createCheckIn } from '../lib/api'
import { buildMoodRecordMap, createMoodRecord, MOOD_RECORDS_UPDATED_EVENT, readMoodRecords, saveMoodRecord } from '../lib/mood-records'
import { streamChatSessionMessage } from '../lib/chat-stream'
import type { ChatMessage, MoodRecord, MoodType } from '../lib/types'

interface MoodPageProps {
  locale: Locale
  onLocaleChange: (locale: Locale) => void
  onLogout: () => void
}

function createLocalMessageId(prefix: 'user' | 'assistant'): string {
  return `local-${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
}

interface DisplayMessage {
  id: string
  role: 'user' | 'assistant'
  content: string
  time: string
  status?: 'pending' | 'completed' | 'failed'
}

function chatMessageToDisplay(msg: ChatMessage): DisplayMessage {
  return {
    id: msg.id,
    role: msg.role,
    content: msg.content,
    time: new Date(msg.timestamp).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
    status: msg.status,
  }
}

// ── Mood → quality score (higher = better mood) ──

const moodQualityMap: Record<MoodType, number> = {
  happy: 5,
  neutral: 3,
  confused: 2,
  anxious: 1,
  stressed: 1,
}

function qualityToColor(score: number): string {
  if (score >= 5) return 'rgba(86, 182, 100, 0.65)'   // green – happy
  if (score >= 3) return 'rgba(195, 175, 95, 0.45)'    // warm olive – neutral
  if (score >= 2) return 'rgba(205, 140, 75, 0.5)'     // amber – confused
  return 'rgba(200, 85, 75, 0.55)'                      // muted red – anxious / stressed
}

function inferMoodType(content: string): MoodType {
  const normalized = content.toLowerCase()

  if (/(不开心|不高兴|难过|伤心|失落|低落|沮丧|郁闷|委屈|压抑|难受|不舒服|sad|down|upset|unhappy|depressed|frustrated|disappointed)/.test(normalized)) return 'stressed'
  if (/(焦虑|担心|害怕|紧张|慌|心慌|没底|anxious|worried|nervous|afraid)/.test(normalized)) return 'anxious'
  if (/(压力|崩溃|累|疲惫|疲倦|烦|烦躁|撑不住|压得喘不过气|stress|stressed|overwhelmed|exhausted|burnt)/.test(normalized)) return 'stressed'
  if (/(困惑|迷茫|不知道|纠结|复杂|好复杂|心里乱|乱糟糟|说不清|confused|lost|uncertain|unsure)/.test(normalized)) return 'confused'
  if (/(开心|高兴|满意|轻松|快乐|有希望|happy|great|good|proud|relieved|calm)/.test(normalized)) return 'happy'

  return 'neutral'
}

function getMoodLabel(moodType: MoodType, locale: Locale): string {
  const moodLabels: Record<MoodType, string> = locale === 'en'
    ? { happy: 'Happy', neutral: 'Calm', confused: 'Confused', anxious: 'Anxious', stressed: 'Stressed' }
    : { happy: '开心', neutral: '平静', confused: '困惑', anxious: '焦虑', stressed: '压力大' }

  return moodLabels[moodType]
}

function getMoodHint(moodType: MoodType, locale: Locale): string {
  const moodHints: Record<MoodType, string> = locale === 'en'
    ? {
        happy: 'A light, bright day.',
        neutral: 'Steady and quiet.',
        confused: 'A day with mixed thoughts.',
        anxious: 'A day that felt tense.',
        stressed: 'A day that felt heavy.',
      }
    : {
        happy: '轻盈而明亮的一天。',
        neutral: '平稳、安静的一天。',
        confused: '思绪有些纷杂的一天。',
        anxious: '内心有些绷紧的一天。',
        stressed: '情绪偏沉重的一天。',
      }

  return moodHints[moodType]
}

function formatCalendarDate(dateKey: string, locale: Locale): string {
  const date = new Date(`${dateKey}T00:00:00`)
  if (locale === 'zh') {
    return `${date.getMonth() + 1}月${date.getDate()}日`
  }

  return date.toLocaleDateString('en-US', { month: 'short', day: 'numeric' })
}

// ── Date helpers (inspired by StudyPlanPage) ──

function toDateKey(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function getCalendarGrid(year: number, month: number): (Date | null)[][] {
  const firstDay = new Date(year, month, 1)
  const startDow = firstDay.getDay() === 0 ? 6 : firstDay.getDay() - 1 // Mon = 0
  const daysInMonth = new Date(year, month + 1, 0).getDate()
  const cells: (Date | null)[][] = []
  let week: (Date | null)[] = Array(startDow).fill(null)

  for (let day = 1; day <= daysInMonth; day++) {
    week.push(new Date(year, month, day))
    if (week.length === 7) {
      cells.push(week)
      week = []
    }
  }
  if (week.length > 0) {
    while (week.length < 7) week.push(null)
    cells.push(week)
  }
  return cells
}

const zhWeekdays = ['一', '二', '三', '四', '五', '六', '日']
const enWeekdays = ['M', 'T', 'W', 'T', 'F', 'S', 'S']

const zhMonths = [
  '一月', '二月', '三月', '四月', '五月', '六月',
  '七月', '八月', '九月', '十月', '十一月', '十二月',
]

// ── Fireflies ──

const fireflyConfig = [
  { top: '12%', left: '8%', size: 4, delay: 0, duration: 7 },
  { top: '22%', left: '82%', size: 3, delay: 2.5, duration: 9 },
  { top: '55%', left: '15%', size: 5, delay: 4, duration: 8 },
  { top: '40%', left: '68%', size: 3, delay: 1, duration: 10 },
  { top: '70%', left: '45%', size: 4, delay: 3, duration: 7.5 },
  { top: '30%', left: '38%', size: 3, delay: 5.5, duration: 8.5 },
]

// ── Static messages ──

function getStaticMessages(locale: Locale): DisplayMessage[] {
  if (locale === 'en') {
    return [
      {
        id: 'm1',
        role: 'assistant',
        content:
          'Good evening, traveler. The lamp is warm and the room is quiet. Whatever feels too heavy to carry alone can rest here for a while.',
        time: '2:03 AM',
      },
      {
        id: 'm2',
        role: 'user',
        content:
          'Everything felt too noisy today. I do not need advice right away — I just want a place where my thoughts can land softly.',
        time: '2:11 AM',
      },
      {
        id: 'm3',
        role: 'assistant',
        content:
          'Then let this be that place. You do not have to speak perfectly here; you only have to be honest enough for your heart to breathe a little slower.',
        time: '2:12 AM',
      },
    ]
  }

  return [
    {
      id: 'm1',
      role: 'assistant',
      content:
        '晚上好，旅人。灯火是暖的，房间也是安静的。那些暂时太沉重、还无法独自背负的情绪，都可以先放在这里。',
      time: '2:03 AM',
    },
    {
      id: 'm2',
      role: 'user',
      content:
        '今天的一切都太吵了。我现在不一定需要建议，我只是想要一个能让思绪轻轻落下来的地方。',
      time: '2:11 AM',
    },
    {
      id: 'm3',
      role: 'assistant',
      content:
        '那这里就先做你的落脚处吧。在这里，你不需要把话说得多么完整，只需要诚实一点点，让心慢慢把呼吸找回来。',
      time: '2:12 AM',
    },
  ]
}

// ── Legend component ──

function MoodLegend({ locale }: { locale: Locale }) {
  const legendItems: { moodType: MoodType; label: string }[] = [
    { moodType: 'happy', label: getMoodLabel('happy', locale) },
    { moodType: 'neutral', label: getMoodLabel('neutral', locale) },
    { moodType: 'confused', label: getMoodLabel('confused', locale) },
    { moodType: 'anxious', label: getMoodLabel('anxious', locale) },
    { moodType: 'stressed', label: getMoodLabel('stressed', locale) },
  ]

  return (
    <div className="flex flex-wrap gap-x-3 gap-y-1.5 mt-4">
      {legendItems.map(({ moodType, label }) => (
        <div key={moodType} className="flex items-center gap-1.5">
          <span
            className="inline-block w-3 h-3 rounded-sm"
            style={{ background: qualityToColor(moodQualityMap[moodType]) }}
          />
          <span style={{ fontSize: '11px', color: '#a89880' }}>{label}</span>
        </div>
      ))}
    </div>
  )
}

// ── Calendar component ──

function EmotionCalendar({
  locale,
  moodRecordMap,
}: {
  locale: Locale
  moodRecordMap: Map<string, MoodRecord>
}) {
  const now = new Date()
  const [viewYear, setViewYear] = useState(now.getFullYear())
  const [viewMonth, setViewMonth] = useState(now.getMonth())
  const [selectedDateKey, setSelectedDateKey] = useState<string | null>(() => {
    const todayKey = toDateKey(now)
    if (moodRecordMap.has(todayKey)) {
      return todayKey
    }

    const lastMoodEntry = Array.from(moodRecordMap.keys()).pop()
    return lastMoodEntry ?? null
  })
  const todayKey = toDateKey(now)

  useEffect(() => {
    if (selectedDateKey && moodRecordMap.has(selectedDateKey)) {
      return
    }

    if (moodRecordMap.has(todayKey)) {
      setSelectedDateKey(todayKey)
      return
    }

    setSelectedDateKey(Array.from(moodRecordMap.keys()).pop() ?? null)
  }, [moodRecordMap, selectedDateKey, todayKey])

  const grid = useMemo(() => getCalendarGrid(viewYear, viewMonth), [viewYear, viewMonth])
  const weekdays = locale === 'zh' ? zhWeekdays : enWeekdays

  const monthLabel = locale === 'zh'
    ? `${viewYear}年 ${zhMonths[viewMonth]}`
    : new Date(viewYear, viewMonth).toLocaleDateString('en-US', { month: 'long', year: 'numeric' })

  function handlePrev() {
    if (viewMonth === 0) {
      setViewMonth(11)
      setViewYear((y) => y - 1)
    } else {
      setViewMonth((m) => m - 1)
    }
  }

  function handleNext() {
    if (viewMonth === 11) {
      setViewMonth(0)
      setViewYear((y) => y + 1)
    } else {
      setViewMonth((m) => m + 1)
    }
  }

  const selectedRecord = selectedDateKey ? moodRecordMap.get(selectedDateKey) : undefined
  const selectedMood = selectedRecord?.moodType
  const selectedSummary = selectedMood && selectedDateKey
    ? `${formatCalendarDate(selectedDateKey, locale)} · ${getMoodLabel(selectedMood, locale)}`
    : locale === 'zh'
      ? '选中日期后，可以在这里看到当天的情绪摘要。'
      : 'Select a day to see the mood summary here.'

  return (
    <div>
      {/* Month navigation */}
      <div className="flex items-center justify-between mb-4">
        <button
          onClick={handlePrev}
          className="p-1.5 rounded-lg transition-colors cursor-pointer hover:bg-white/5"
          style={{ color: '#a89880' }}
          aria-label={locale === 'zh' ? '查看上一个月' : 'Previous month'}
        >
          <ChevronLeft className="size-4" />
        </button>
        <span className="text-sm font-semibold tracking-wide" style={{ color: '#e8d5b0' }}>
          {monthLabel}
        </span>
        <button
          onClick={handleNext}
          className="p-1.5 rounded-lg transition-colors cursor-pointer hover:bg-white/5"
          style={{ color: '#a89880' }}
          aria-label={locale === 'zh' ? '查看下一个月' : 'Next month'}
        >
          <ChevronRight className="size-4" />
        </button>
      </div>

      {/* Weekday header row */}
      <div className="grid grid-cols-7 gap-1 mb-1">
        {weekdays.map((wd, i) => (
          <div
            key={i}
            className="text-center font-medium"
            style={{ fontSize: '11px', color: '#8a7a65' }}
          >
            {wd}
          </div>
        ))}
      </div>

      {/* Day cells — 7-column grid like DashboardPage */}
      <div className="grid grid-cols-7 gap-1">
        {grid.flat().map((date, idx) => {
          if (!date) {
            return <div key={`empty-${idx}`} className="aspect-square" />
          }

          const key = toDateKey(date)
          const record = moodRecordMap.get(key)
          const mood = record?.moodType
          const isToday = key === todayKey
          const isSelected = key === selectedDateKey

          const cellBg = mood
            ? qualityToColor(moodQualityMap[mood])
            : 'rgba(255, 255, 255, 0.04)'

          const cellBorder = isSelected
            ? '2px solid rgba(250, 240, 220, 0.9)'
            : isToday
              ? '1px solid rgba(232, 168, 76, 0.5)'
              : '1px solid transparent'

          return (
            <button
              type="button"
              key={key}
              title={mood ? `${key} — ${getMoodLabel(mood, locale)}` : key}
              onClick={() => setSelectedDateKey(key)}
              className="aspect-square rounded-md flex items-center justify-center transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-300/70 focus-visible:ring-offset-2 focus-visible:ring-offset-[#2d2118]"
              aria-pressed={isSelected}
              aria-label={mood
                ? `${formatCalendarDate(key, locale)}，${getMoodLabel(mood, locale)}`
                : locale === 'zh'
                  ? `${formatCalendarDate(key, locale)}，暂无情绪记录`
                  : `${formatCalendarDate(key, locale)}, no mood recorded`}
              style={{
                background: cellBg,
                border: cellBorder,
                color: mood ? 'rgba(250, 240, 220, 0.9)' : 'rgba(168, 152, 128, 0.5)',
                fontSize: '11px',
                fontWeight: isToday ? 700 : 400,
              }}
            >
              {date.getDate()}
            </button>
          )
        })}
      </div>

      <MoodLegend locale={locale} />

      <div className="mood-pinned-note rounded-2xl px-4 pb-4 pt-5 mt-5">
        <span
          className="mood-pin"
          style={{ background: selectedMood ? qualityToColor(moodQualityMap[selectedMood]) : '#d4943a' }}
        />
        <div className="flex items-start justify-between gap-3">
          <div>
            <p className="text-[11px] uppercase tracking-[0.22em]" style={{ color: '#8a7a65' }}>
              {locale === 'zh' ? '情绪摘记' : 'Mood Note'}
            </p>
            <p className="mt-2 text-sm font-semibold" style={{ color: '#3a2a1a' }}>
              {selectedSummary}
            </p>
            <p className="mt-2 text-xs leading-relaxed" style={{ color: '#5a4a35' }}>
              {selectedMood
                ? getMoodHint(selectedMood, locale)
                : locale === 'zh'
                  ? '还没有记录的日期，会保留一块安静的留白。'
                  : 'Days without records stay as a quiet blank space.'}
            </p>
            {selectedRecord?.content && (
              <p className="mt-2 text-xs leading-relaxed" style={{ color: '#5a4a35' }}>
                {selectedRecord.content}
              </p>
            )}
          </div>
          <span
            className="inline-flex items-center rounded-full px-2.5 py-1 text-[11px] font-semibold"
            style={{
              background: selectedMood ? qualityToColor(moodQualityMap[selectedMood]) : 'rgba(212, 148, 58, 0.18)',
              color: selectedMood ? '#faf0dc' : '#6b5744',
            }}
          >
            {selectedMood
              ? getMoodLabel(selectedMood, locale)
              : locale === 'zh'
                ? '留白'
                : 'Blank'}
          </span>
        </div>
      </div>
    </div>
  )
}

// ── Main page ──

export function MoodPage({ locale, onLocaleChange, onLogout }: MoodPageProps) {
  const containerRef = useRef<HTMLDivElement>(null)
  const messagesEndRef = useRef<HTMLDivElement>(null)
  const abortControllerRef = useRef<AbortController | null>(null)

  const [mobileView, setMobileView] = useState<'chat' | 'calendar'>('chat')
  const [activeSessionId, setActiveSessionId] = useState<string | null>(null)
  const [inputValue, setInputValue] = useState('')
  const [isStreaming, setIsStreaming] = useState(false)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [liveMessages, setLiveMessages] = useState<ChatMessage[]>([])
  const [moodRecords, setMoodRecords] = useState<MoodRecord[]>(() => readMoodRecords())

  const staticMessages = useMemo(() => getStaticMessages(locale).map((m): DisplayMessage => m), [locale])
  const moodRecordMap = useMemo(() => buildMoodRecordMap(moodRecords), [moodRecords])

  const displayMessages = useMemo(
    () => [...staticMessages, ...liveMessages.map(chatMessageToDisplay)],
    [staticMessages, liveMessages],
  )

  // Auto-scroll to bottom when messages change
  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' })
  }, [displayMessages])

  // Cleanup abort on unmount
  useEffect(() => {
    return () => {
      abortControllerRef.current?.abort()
    }
  }, [])

  useEffect(() => {
    const reloadMoodRecords = () => {
      setMoodRecords(readMoodRecords())
    }

    window.addEventListener('focus', reloadMoodRecords)
    window.addEventListener('pageshow', reloadMoodRecords)
    window.addEventListener('storage', reloadMoodRecords)
    window.addEventListener(MOOD_RECORDS_UPDATED_EVENT, reloadMoodRecords)

    return () => {
      window.removeEventListener('focus', reloadMoodRecords)
      window.removeEventListener('pageshow', reloadMoodRecords)
      window.removeEventListener('storage', reloadMoodRecords)
      window.removeEventListener(MOOD_RECORDS_UPDATED_EVENT, reloadMoodRecords)
    }
  }, [])

  const sendMessage = useCallback(
    async (content: string) => {
      if (!content.trim() || isStreaming) return

      const trimmedContent = content.trim()
      let sessionId = activeSessionId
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
        const d = new Date()
        await createCheckIn(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`)
        markTodayCheckIn()
      } catch (error: unknown) {
        setErrorMessage((prev) =>
          prev ??
          (error instanceof Error
            ? error.message
            : locale === 'zh'
              ? '打卡失败'
              : 'Check-in failed'),
        )
      }

      try {
        setInputValue('')
        setIsStreaming(true)
        setErrorMessage(null)
        setLiveMessages((prev) => [
          ...prev,
          optimisticUserMessage,
          optimisticAssistantMessage,
        ])

        const moodType = await analyzeMoodMessage(trimmedContent).catch(() => inferMoodType(trimmedContent))
        const moodRecord = createMoodRecord({
          content: trimmedContent,
          moodType,
        })
        saveMoodRecord(moodRecord)
        setMoodRecords(readMoodRecords())

        if (!sessionId) {
          const newSession = await createChatSessionByScene('mood', trimmedContent)
          sessionId = newSession.id
          setActiveSessionId(newSession.id)
        }

        if (!sessionId) {
          throw new Error(locale === 'zh' ? '会话不存在' : 'Missing chat session')
        }

        const abortController = new AbortController()
        abortControllerRef.current = abortController

        for await (const event of streamChatSessionMessage(sessionId, trimmedContent, {
          signal: abortController.signal,
          scene: 'mood',
        })) {
          if (event.type === 'start') {
            setLiveMessages((prev) => {
              const hasUser = prev.some((m) => m.id === event.userMessage.id)
              const hasAssistant = prev.some((m) => m.id === event.assistantMessage.id)
              const normalizedMessages = prev.map((message) => {
                if (message.id === optimisticUserMessage.id) {
                  return event.userMessage
                }

                if (message.id === optimisticAssistantMessage.id) {
                  return event.assistantMessage
                }

                return message
              })
              const normalizedHasUser = normalizedMessages.some((message) => message.id === event.userMessage.id)
              const normalizedHasAssistant = normalizedMessages.some((message) => message.id === event.assistantMessage.id)

              return [
                ...normalizedMessages,
                ...(hasUser || normalizedHasUser ? [] : [event.userMessage]),
                ...(hasAssistant || normalizedHasAssistant ? [] : [event.assistantMessage]),
              ]
            })
            continue
          }

          if (event.type === 'chunk') {
            setLiveMessages((prev) =>
              prev.map((m) =>
                m.id === event.assistantMessageId || m.id === optimisticAssistantMessage.id
                  ? { ...m, content: `${m.content}${event.content}`, status: 'pending' as const }
                  : m,
              ),
            )
            continue
          }

          if (event.type === 'complete') {
            setLiveMessages((prev) =>
              prev.map((m) =>
                m.id === event.assistantMessage.id || m.id === optimisticAssistantMessage.id
                  ? event.assistantMessage
                  : m,
              ),
            )
            continue
          }

          // error event
          setLiveMessages((prev) =>
            prev.map((m) =>
              m.id === event.assistantMessage.id || m.id === optimisticAssistantMessage.id
                ? event.assistantMessage
                : m,
            ),
          )
          setErrorMessage(event.message)
        }
      } catch (error: unknown) {
        if (error instanceof Error && error.name === 'AbortError') {
          setErrorMessage(locale === 'zh' ? '已停止生成' : 'Streaming stopped')
        } else {
          setErrorMessage(
            error instanceof Error
              ? error.message
              : locale === 'zh' ? '发送消息失败' : 'Failed to send message',
          )
        }
      } finally {
        abortControllerRef.current = null
        setIsStreaming(false)
      }
    },
    [activeSessionId, isStreaming, locale],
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

  useEffect(() => {
    const ctx = gsap.context(() => {
      const items = gsap.utils.toArray('.treehole-animate')

      items.forEach((item, index) => {
        gsap.fromTo(
          item as gsap.TweenTarget,
          { opacity: 0, y: 24 },
          {
            opacity: 1,
            y: 0,
            duration: 0.8,
            ease: 'power3.out',
            delay: index * 0.12,
          },
        )
      })
    }, containerRef)

    return () => ctx.revert()
  }, [])

  const pageTitle = locale === 'zh' ? '情绪树洞' : 'Mood Tree Hole'
  const pageSubtitle =
    locale === 'zh'
      ? '把难以开口的话，放进一个温柔、安静、不会打断你的地方。'
      : 'A quiet, warm place for the thoughts that are hard to say out loud.'

  const inputPlaceholder =
    locale === 'zh' ? '在这里轻轻写下你的心事……' : 'Write your thoughts here gently...'

  const calendarTitle = locale === 'zh' ? '情绪日历' : 'Emotion Calendar'
  const calendarSubtitle =
    locale === 'zh'
      ? '每一天的颜色，都在静静记录你内心的温度。'
      : 'Each day\'s color quietly records the warmth within you.'

  return (
    <div className="mood-treehouse h-screen overflow-hidden flex flex-col" ref={containerRef}>
      <div className="fixed inset-0 pointer-events-none overflow-hidden" style={{ zIndex: 1 }}>
        <div
          className="mood-glow"
          style={{ width: 420, height: 420, top: '8%', left: '50%', transform: 'translateX(-50%)' }}
        />
        <div className="mood-glow" style={{ width: 280, height: 280, bottom: '15%', right: '10%' }} />
        {fireflyConfig.map((firefly, index) => (
          <span
            key={index}
            className="mood-firefly"
            style={{
              top: firefly.top,
              left: firefly.left,
              width: firefly.size,
              height: firefly.size,
              animation: `mood-firefly-drift ${firefly.duration}s ease-in-out ${firefly.delay}s infinite`,
            }}
          />
        ))}
      </div>

      <PageHeader locale={locale} onLocaleChange={onLocaleChange} onLogout={onLogout} />
      <div
        className="h-px bg-gradient-to-r from-transparent via-amber-500/20 to-transparent relative"
        style={{ zIndex: 50 }}
      />

      {/* ── Mobile-only toggle between chat and calendar ── */}
      <div className="lg:hidden flex items-center gap-1 px-4 pt-3 relative" style={{ zIndex: 10 }}>
        <button
          type="button"
          onClick={() => setMobileView('chat')}
          className={`flex-1 py-2 rounded-l-xl text-xs font-medium transition-colors cursor-pointer ${
            mobileView === 'chat'
              ? 'text-[#3a2a1a]'
              : 'text-[#8a7a65]'
          }`}
          style={{
            background: mobileView === 'chat'
              ? 'rgba(232, 168, 76, 0.18)'
              : 'rgba(255, 255, 255, 0.04)',
          }}
        >
          {locale === 'zh' ? '树洞对话' : 'Chat'}
        </button>
        <button
          type="button"
          onClick={() => setMobileView('calendar')}
          className={`flex-1 py-2 rounded-r-xl text-xs font-medium transition-colors cursor-pointer ${
            mobileView === 'calendar'
              ? 'text-[#3a2a1a]'
              : 'text-[#8a7a65]'
          }`}
          style={{
            background: mobileView === 'calendar'
              ? 'rgba(232, 168, 76, 0.18)'
              : 'rgba(255, 255, 255, 0.04)',
          }}
        >
          {locale === 'zh' ? '情绪日历' : 'Calendar'}
        </button>
      </div>

      {/* ── Two-column layout: calendar (left) + chat (right) ── */}
      <div className="flex-1 min-h-0 flex flex-col lg:flex-row relative" style={{ zIndex: 10 }}>

        {/* ── Left panel: Emotion Calendar ── */}
        <aside className={`mood-cork-board lg:w-72 xl:w-80 shrink-0 lg:overflow-y-auto custom-scrollbar lg:border-r ${mobileView !== 'calendar' ? 'hidden lg:block' : ''}`}
          style={{
            borderColor: 'rgba(212, 148, 58, 0.08)',
          }}
        >
          {/* Mobile: horizontal card, Desktop: vertical sidebar */}
          <div className="p-4 lg:p-6 lg:h-full lg:flex lg:flex-col">
            <div className="mood-pinned-note rounded-[1.75rem] px-4 pb-5 pt-6 lg:flex-1 lg:min-h-0 lg:px-5 lg:pb-6">
              <span className="mood-pin" style={{ background: '#d4943a' }} />
              {/* Calendar header */}
              <div className="mb-5 lg:mb-6">
                <h2 className="text-base font-semibold tracking-tight mb-1" style={{ color: '#3a2a1a' }}>
                  {calendarTitle}
                </h2>
                <p className="text-xs leading-relaxed" style={{ color: '#7c6a55' }}>
                  {calendarSubtitle}
                </p>
              </div>

              <EmotionCalendar locale={locale} moodRecordMap={moodRecordMap} />
            </div>
          </div>
        </aside>

        {/* ── Right panel: Chat area with fixed composer ── */}
        <div className={`flex-1 min-h-0 flex flex-col lg:min-w-0 ${mobileView !== 'chat' ? 'hidden lg:flex' : ''}`}>
          {/* Scrollable message area */}
          <div className="flex-1 min-h-0 overflow-y-auto custom-scrollbar">
            <div className="max-w-2xl mx-auto px-4 lg:px-6 py-8 md:py-12 pb-8 md:pb-10">
              <motion.div
                initial={{ opacity: 0, y: 20 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.6 }}
                className="treehole-animate text-center mb-10 space-y-3"
              >
                <div className="flex justify-center mb-5">
                  <div
                    className="w-14 h-14 rounded-full flex items-center justify-center"
                    style={{
                      background:
                        'radial-gradient(circle, rgba(232, 168, 76, 0.2) 0%, rgba(232, 168, 76, 0.05) 70%)',
                    }}
                  >
                    <TreePine className="size-7" style={{ color: '#e8a84c' }} />
                  </div>
                </div>
                <h1 className="text-2xl md:text-3xl tracking-tight font-semibold" style={{ color: '#faf0dc' }}>
                  {pageTitle}
                </h1>
                <p className="text-sm italic max-w-xl mx-auto" style={{ color: 'rgba(232, 213, 176, 0.58)' }}>
                  {pageSubtitle}
                </p>
              </motion.div>

              <div className="space-y-6 md:space-y-8">
                {errorMessage && (
                  <motion.div
                    initial={{ opacity: 0, y: 8 }}
                    animate={{ opacity: 1, y: 0 }}
                    className="max-w-2xl mx-auto rounded-2xl px-4 py-3 text-sm"
                    style={{
                      background: 'rgba(200, 85, 75, 0.12)',
                      border: '1px solid rgba(200, 85, 75, 0.25)',
                      color: '#d4906b',
                    }}
                  >
                    {errorMessage}
                  </motion.div>
                )}

                {displayMessages.map((message, index) => {
                  const isUser = message.role === 'user'
                  const isLive = index >= staticMessages.length
                  const isPendingAssistant = !isUser && message.status === 'pending'

                  return (
                    <motion.div
                      key={message.id}
                      initial={isLive ? { opacity: 0, y: 15 } : false}
                      animate={{ opacity: 1, y: 0 }}
                      transition={{ duration: 0.5, delay: isLive ? 0.1 : 0.3 + (index < staticMessages.length ? index : 0) * 0.2 }}
                      className={!isLive ? 'treehole-animate flex justify-center' : 'flex justify-center'}
                    >
                      <div className="flex items-end gap-3 max-w-2xl w-full justify-center">
                        {!isUser && (
                          <div
                            className="flex-shrink-0 w-8 h-8 rounded-full flex items-center justify-center mt-1"
                            style={{ background: 'rgba(232, 168, 76, 0.15)' }}
                          >
                            <Heart className="size-4" style={{ color: '#e8a84c' }} />
                          </div>
                        )}

                        <div
                          className={`w-full max-w-[88%] md:max-w-[78%] rounded-2xl px-5 py-4 shadow-elegant ${
                            isUser ? 'rounded-br-md' : 'mood-parchment-msg rounded-bl-md'
                          }`}
                          style={
                            isUser
                              ? {
                                  background: 'linear-gradient(145deg, #e6d8c8 0%, #d8c2ae 100%)',
                                  color: '#2e241e',
                                  border: '1px solid rgba(191, 166, 144, 0.5)',
                                }
                              : undefined
                          }
                        >
                          <p className={`text-sm md:text-base leading-relaxed whitespace-pre-wrap ${isUser ? 'italic' : ''}`}>
                            {message.content}
                          </p>
                          {isPendingAssistant && <span className="typing-cursor" />}
                          <div
                            className="mt-3 flex justify-between items-center"
                            style={{ fontSize: '10px', letterSpacing: '0.1em', textTransform: 'uppercase' }}
                          >
                            <span style={{ color: isUser ? '#5a4a40' : '#8a7a65' }}>
                              {isUser ? (locale === 'zh' ? '你' : 'You') : locale === 'zh' ? '树洞回声' : 'The Tree Hole'}
                            </span>
                            <span style={{ color: isUser ? '#5a4a40' : '#8a7a65' }}>{message.time}</span>
                          </div>
                        </div>

                        {isUser && (
                          <div
                            className="flex-shrink-0 w-8 h-8 rounded-full flex items-center justify-center mt-1"
                            style={{
                              background: 'rgba(212, 148, 58, 0.16)',
                              border: '1px solid rgba(212, 148, 58, 0.28)',
                            }}
                          >
                            <TreePine className="size-4" style={{ color: '#e8a84c' }} />
                          </div>
                        )}
                      </div>
                    </motion.div>
                  )
                })}

                {!isStreaming && (
                  <motion.div
                    initial={{ opacity: 0 }}
                    animate={{ opacity: 1 }}
                    transition={{ duration: 0.5, delay: 1 }}
                    className="treehole-animate flex justify-center"
                  >
                    <div className="flex items-center gap-3 max-w-2xl w-full justify-start pl-2 sm:pl-10">
                      <div
                        className="w-8 h-8 rounded-full flex items-center justify-center"
                        style={{ background: 'rgba(232, 168, 76, 0.15)' }}
                      >
                        <div className="flex items-center gap-1">
                          <span
                            className="block w-1.5 h-1.5 rounded-full"
                            style={{ background: '#e8a84c', animation: 'mood-dot-bounce 1.4s infinite ease-in-out 0s' }}
                          />
                          <span
                            className="block w-1.5 h-1.5 rounded-full"
                            style={{ background: '#e8a84c', animation: 'mood-dot-bounce 1.4s infinite ease-in-out 0.2s' }}
                          />
                          <span
                            className="block w-1.5 h-1.5 rounded-full"
                            style={{ background: '#e8a84c', animation: 'mood-dot-bounce 1.4s infinite ease-in-out 0.4s' }}
                          />
                        </div>
                      </div>
                      <span
                        className="text-xs font-bold italic"
                        style={{ color: '#a89880', letterSpacing: '0.1em', textTransform: 'uppercase' }}
                      >
                        {locale === 'zh' ? '树洞正在安静地听……' : 'The tree hole is listening...'}
                      </span>
                    </div>
                  </motion.div>
                )}

                <div ref={messagesEndRef} />
              </div>
            </div>
          </div>

          {/* ── Composer: fixed at bottom of the chat panel ── */}
          <div className="shrink-0 mood-desk p-4">
            <div className="max-w-2xl mx-auto">
              <div
                className="flex items-end gap-2 p-2 rounded-2xl"
                style={{
                  background: 'linear-gradient(145deg, #f5e6c8 0%, #eddcb5 100%)',
                  boxShadow: '0 -4px 20px rgba(232, 168, 76, 0.08), 0 2px 10px rgba(0,0,0,0.2)',
                }}
              >
                <textarea
                  value={inputValue}
                  onChange={(e) => setInputValue(e.target.value)}
                  onKeyDown={handleKeyDown}
                  placeholder={inputPlaceholder}
                  rows={1}
                  className="flex-1 resize-none px-3 py-2 text-sm outline-none max-h-32 min-h-[36px] bg-transparent"
                  style={{ color: '#3a2a1a', height: 'auto', overflow: 'hidden' }}
                  aria-label={inputPlaceholder}
                  onInput={(e) => {
                    const el = e.currentTarget
                    el.style.height = 'auto'
                    el.style.height = `${Math.min(el.scrollHeight, 128)}px`
                  }}
                />
                <button
                  type="button"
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
                      ? 'hover:opacity-90'
                      : inputValue.trim()
                        ? 'hover:opacity-90'
                        : 'cursor-not-allowed'
                  }`}
                  style={{
                    background: isStreaming
                      ? 'rgba(200, 85, 75, 0.7)'
                      : inputValue.trim()
                        ? '#c4a878'
                        : 'rgba(196, 168, 120, 0.5)',
                    color: isStreaming
                      ? '#faf0dc'
                      : inputValue.trim()
                        ? '#3a2a1a'
                        : '#8a7a65',
                  }}
                  title={isStreaming
                    ? (locale === 'zh' ? '停止' : 'Stop')
                    : (locale === 'zh' ? '发送' : 'Send')}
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

      <style>{`
        @keyframes mood-dot-bounce {
          0%, 80%, 100% { transform: translateY(0); }
          40% { transform: translateY(-6px); }
        }
      `}</style>
    </div>
  )
}
