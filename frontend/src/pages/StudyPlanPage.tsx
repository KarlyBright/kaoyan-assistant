import { useState, useEffect, useCallback, useRef, useMemo } from 'react'
import { motion, AnimatePresence } from 'framer-motion'
import {
  Plus,
  Trash2,
  X,
  Check,
  BarChart3,
  Target,
  TrendingUp,
} from 'lucide-react'
import { PageHeader } from '../components/PageHeader'
import { markTodayCheckIn } from '../lib/checkins'
import { type Locale } from '../lib/copy'
import { getCopy } from '../lib/copy'
import { readStorage, writeStorage } from '../lib/storage'
import { getScopedStorageKey, patchAuthSessionUser } from '../lib/auth'
import {
  createWeeklyPlan,
  createStudyPhase,
  createStudyMilestone,
  createStudyTask,
  deleteStudyPhase,
  deleteStudyMilestone,
  deleteStudyTask,
  getStudyPlan,
  resetStudyPlan,
  updateStudyPlanProfile,
  updateStudyPhase,
  updateStudyMilestone,
  updateStudyTask,
  updateWeeklyPlan,
} from '../lib/api'
import type { PlanView, Task, Priority, Milestone, StudyPlanData, WeeklyPlan, StudyPlanProfile, Phase } from '../lib/types'

const USER_PROFILE_KEY = 'kaoyan-user-profile'
const LEGACY_DRAFT_MOTTO = '手动创建的草稿计划'
const DEFAULT_MOTTO = '先稳住节奏，再慢慢变强'
const DAILY_FOCUS_TASK_TYPE = 'daily_focus'

function normalizeMotto(value?: string): string {
  const trimmed = value?.trim() ?? ''
  if (!trimmed || trimmed === LEGACY_DRAFT_MOTTO) {
    return DEFAULT_MOTTO
  }
  return trimmed
}

function getToday(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function getWeekDates(): string[] {
  const today = new Date()
  const dayOfWeek = today.getDay() === 0 ? 6 : today.getDay() - 1 // Monday = 0
  const monday = new Date(today)
  monday.setDate(today.getDate() - dayOfWeek)
  const dates: string[] = []
  for (let i = 0; i < 7; i++) {
    const d = new Date(monday)
    d.setDate(monday.getDate() + i)
    dates.push(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`)
  }
  return dates
}

function formatDate(dateStr: string, locale: Locale): string {
  const d = new Date(dateStr + 'T00:00:00')
  if (locale === 'zh') {
    const weekdays = ['日', '一', '二', '三', '四', '五', '六']
    return `${d.getFullYear()}年${d.getMonth() + 1}月${d.getDate()}日 星期${weekdays[d.getDay()]}`
  }
  return d.toLocaleDateString('en-US', {
    year: 'numeric',
    month: 'long',
    day: 'numeric',
    weekday: 'long',
  })
}

function formatShortDate(dateStr: string, locale: Locale): string {
  const d = new Date(dateStr + 'T00:00:00')
  if (locale === 'zh') {
    const weekdays = ['一', '二', '三', '四', '五', '六', '日']
    const dayIdx = d.getDay() === 0 ? 6 : d.getDay() - 1
    return `${d.getMonth() + 1}/${d.getDate()} 周${weekdays[dayIdx]}`
  }
  return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' })
}

function getWeekdayLabel(dateStr: string, locale: Locale): string {
  const d = new Date(dateStr + 'T00:00:00')
  if (locale === 'zh') {
    const weekdays = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
    const dayIdx = d.getDay() === 0 ? 6 : d.getDay() - 1
    return weekdays[dayIdx]
  }

  return d.toLocaleDateString('en-US', { weekday: 'short' })
}

function getTasksForDate(tasks: Task[], date: string): Task[] {
  return tasks
    .filter((task) => task.date === date)
    .sort((left, right) => {
      const leftOrder = left.sortOrder ?? Number.MAX_SAFE_INTEGER
      const rightOrder = right.sortOrder ?? Number.MAX_SAFE_INTEGER
      if (leftOrder !== rightOrder) {
        return leftOrder - rightOrder
      }
      return left.title.localeCompare(right.title, 'zh-CN')
    })
}

function getDaysRemaining(deadline: string): number {
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  const deadlineDate = new Date(deadline + 'T00:00:00')
  const diff = deadlineDate.getTime() - today.getTime()
  return Math.ceil(diff / (1000 * 60 * 60 * 24))
}

function isDailyFocusTask(task: Task): boolean {
  return task.taskType === DAILY_FOCUS_TASK_TYPE
}

function splitDailyFocusTasks(tasks: Task[]): { focusTask?: Task; actionTasks: Task[] } {
  const focusTask = tasks.find((task) => isDailyFocusTask(task))
  return {
    focusTask,
    actionTasks: tasks.filter((task) => !isDailyFocusTask(task)),
  }
}

function resolveWeekdayIndex(dayLabel?: string): number | null {
  if (!dayLabel) {
    return null
  }

  const normalized = dayLabel.trim().toLowerCase()
  switch (normalized) {
    case '周一':
    case '星期一':
    case '礼拜一':
    case 'monday':
    case 'mon':
      return 0
    case '周二':
    case '星期二':
    case '礼拜二':
    case 'tuesday':
    case 'tue':
    case 'tues':
      return 1
    case '周三':
    case '星期三':
    case '礼拜三':
    case 'wednesday':
    case 'wed':
      return 2
    case '周四':
    case '星期四':
    case '礼拜四':
    case 'thursday':
    case 'thu':
    case 'thur':
    case 'thurs':
      return 3
    case '周五':
    case '星期五':
    case '礼拜五':
    case 'friday':
    case 'fri':
      return 4
    case '周六':
    case '星期六':
    case '礼拜六':
    case 'saturday':
    case 'sat':
      return 5
    case '周日':
    case '星期日':
    case '星期天':
    case '礼拜日':
    case '礼拜天':
    case 'sunday':
    case 'sun':
      return 6
    default:
      return null
  }
}

function normalizeWeekDailyPlan(weekDates: string[], dailyPlan: WeeklyPlan['dailyPlan'], tasks: Task[], locale: Locale) {
  const daysByIndex = new Map<number, NonNullable<WeeklyPlan['dailyPlan']>[number]>()

  dailyPlan?.forEach((day, index) => {
    const weekdayIndex = index < weekDates.length ? index : (resolveWeekdayIndex(day.dayLabel) ?? index)
    if (!daysByIndex.has(weekdayIndex)) {
      daysByIndex.set(weekdayIndex, day)
    }
  })

  return weekDates.map((date, index) => {
    const mappedDay = daysByIndex.get(index)
    const { focusTask, actionTasks } = splitDailyFocusTasks(getTasksForDate(tasks, date))
    const mergedTasks = mappedDay
      ? Array.from(new Set([...mappedDay.tasks ?? [], ...actionTasks.map((task) => task.title)]))
      : actionTasks.map((task) => task.title)

    if (mappedDay) {
      return {
        dayLabel: mappedDay.dayLabel || getWeekdayLabel(date, locale),
        focus: mappedDay.focus || focusTask?.title || '',
        tasks: mergedTasks,
      }
    }

    return {
      dayLabel: getWeekdayLabel(date, locale),
      focus: focusTask?.title ?? '',
      tasks: mergedTasks,
    }
  })
}

function syncTargetProfile(targetSchool: string, targetMajor: string, examSubjects?: string[]): void {
  const storageKey = getScopedStorageKey(USER_PROFILE_KEY)
  const storedProfile = readStorage<Record<string, unknown>>(storageKey, {})
  writeStorage(storageKey, {
    ...storedProfile,
    targetSchool,
    targetMajor,
    ...(examSubjects ? { examSubjects } : {}),
  })
  patchAuthSessionUser((session) => ({
    ...session,
    user: {
      ...session.user,
      targetSchool,
      targetMajor,
      examSubjects,
    },
  }))
}

function clearTargetProfile(): void {
  const storageKey = getScopedStorageKey(USER_PROFILE_KEY)
  const storedProfile = readStorage<Record<string, unknown>>(storageKey, {})
  const { targetSchool: _targetSchool, targetMajor: _targetMajor, ...rest } = storedProfile
  writeStorage(storageKey, rest)
  patchAuthSessionUser((session) => ({
    ...session,
    user: {
      ...session.user,
      targetSchool: '',
      targetMajor: '',
      examSubjects: [],
    },
  }))
}

function createDraftProfile(): StudyPlanProfile {
  const today = new Date()
  const examDate = new Date(today)
  examDate.setMonth(examDate.getMonth() + 8)

  return {
    planId: 'draft-plan',
    planVersion: 0,
    planStatus: 'ACTIVE',
    targetSchool: '',
    targetMajor: '',
      examSubjects: [],
      dailyHours: 4,
      currentProgress: DEFAULT_MOTTO,
    examDate: `${examDate.getFullYear()}-${String(examDate.getMonth() + 1).padStart(2, '0')}-${String(examDate.getDate()).padStart(2, '0')}`,
    confirmedAt: 0,
    updatedAt: Date.now(),
  }
}

function splitSubjectInput(value: string): string[] {
  return value
    .split(/[、,，\n]/)
    .map((item) => item.trim())
    .filter(Boolean)
}

const priorityColors: Record<Priority, string> = {
  high: 'bg-red-500/10 text-red-600 dark:text-red-400',
  medium: 'bg-amber-500/10 text-amber-600 dark:text-amber-400',
  low: 'bg-blue-500/10 text-blue-600 dark:text-blue-400',
}

interface StudyPlanPageProps {
  locale: Locale
  onLocaleChange: (locale: Locale) => void
  onLogout: () => void
}

export function StudyPlanPage({ locale, onLocaleChange, onLogout }: StudyPlanPageProps) {
  const t = getCopy(locale)
  const [planData, setPlanData] = useState<StudyPlanData>({ plan: null, phases: [], tasks: [], milestones: [], weeklyPlans: [], profile: null })
  const [activeView, setActiveView] = useState<PlanView>('daily')
  const [selectedWeekId, setSelectedWeekId] = useState<string | null>(null)
  const [isLoading, setIsLoading] = useState(true)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const containerRef = useRef<HTMLDivElement>(null)

  const reloadStudyPlan = useCallback(async () => {
    setIsLoading(true)
    setErrorMessage(null)

    try {
      const data = await getStudyPlan()
      setPlanData(data)
      if (data.profile) {
        syncTargetProfile(data.profile.targetSchool, data.profile.targetMajor, data.profile.examSubjects)
      } else {
        clearTargetProfile()
      }
      setSelectedWeekId((prev) => {
        if (prev && data.weeklyPlans.some((week) => week.id === prev)) {
          return prev
        }
        return data.weeklyPlans[0]?.id ?? null
      })
    } catch (error: unknown) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : locale === 'en'
            ? 'Failed to load study plan'
            : '学习计划加载失败',
      )
    } finally {
      setIsLoading(false)
    }
  }, [locale])

  useEffect(() => {
    let cancelled = false

    const loadStudyPlan = async () => {
      if (!cancelled) {
        await reloadStudyPlan()
      }
    }

    void loadStudyPlan()

    return () => {
      cancelled = true
    }
  }, [reloadStudyPlan])

  const addTask = useCallback(
    async (title: string, date: string, duration?: number, priority?: Priority) => {
      try {
        await createStudyTask({
          title,
          completed: false,
          date,
          duration,
          priority,
        })

        await reloadStudyPlan()
        setErrorMessage(null)
      } catch (error: unknown) {
        setErrorMessage(
          error instanceof Error
            ? error.message
            : locale === 'en'
              ? 'Failed to create task'
              : '创建任务失败',
        )
      }
    },
    [locale, reloadStudyPlan],
  )

  const toggleTask = useCallback(async (taskId: string) => {
    const currentTask = planData.tasks.find((task) => task.id === taskId)
    if (!currentTask) {
      return
    }

    try {
      await updateStudyTask(taskId, {
        title: currentTask.title,
        completed: !currentTask.completed,
        date: currentTask.date,
        duration: currentTask.duration,
        priority: currentTask.priority,
      })

      if (!currentTask.completed) {
        markTodayCheckIn()
      }

      await reloadStudyPlan()
      setErrorMessage(null)
    } catch (error: unknown) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : locale === 'en'
            ? 'Failed to update task'
            : '更新任务失败',
      )
    }
  }, [locale, planData.tasks, reloadStudyPlan])

  const deleteTaskById = useCallback(async (taskId: string) => {
    try {
      await deleteStudyTask(taskId)
      await reloadStudyPlan()
      setErrorMessage(null)
    } catch (error: unknown) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : locale === 'en'
            ? 'Failed to delete task'
            : '删除任务失败',
      )
    }
  }, [locale, reloadStudyPlan])

  const moveTask = useCallback(async (taskId: string, date: string) => {
    const currentTask = planData.tasks.find((task) => task.id === taskId)
    if (!currentTask) {
      return
    }

    try {
      await updateStudyTask(taskId, {
        title: currentTask.title,
        completed: currentTask.completed,
        date,
        duration: currentTask.duration,
        priority: currentTask.priority,
      })
      await reloadStudyPlan()
      setErrorMessage(null)
    } catch (error: unknown) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : locale === 'en'
            ? 'Failed to move task'
            : '移动任务失败',
      )
    }
  }, [locale, planData.tasks, reloadStudyPlan])

  const editTask = useCallback(async (taskId: string, payload: { title: string; duration?: number; priority?: Priority }) => {
    const currentTask = planData.tasks.find((task) => task.id === taskId)
    if (!currentTask) {
      return
    }

    try {
      await updateStudyTask(taskId, {
        title: payload.title,
        completed: currentTask.completed,
        date: currentTask.date,
        duration: payload.duration,
        priority: payload.priority,
      })
      await reloadStudyPlan()
      setErrorMessage(null)
    } catch (error: unknown) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : locale === 'en'
            ? 'Failed to edit task'
            : '编辑任务失败',
      )
    }
  }, [locale, planData.tasks, reloadStudyPlan])

  const addMilestone = useCallback(
    async (title: string, description: string, deadline: string) => {
      try {
        await createStudyMilestone({
          title,
          description,
          deadline,
          progress: 0,
          subtaskTotal: 0,
          subtaskDone: 0,
        })

        await reloadStudyPlan()
        setErrorMessage(null)
      } catch (error: unknown) {
        setErrorMessage(
          error instanceof Error
            ? error.message
            : locale === 'en'
              ? 'Failed to create milestone'
              : '创建里程碑失败',
        )
      }
    },
    [locale, reloadStudyPlan],
  )

  const updateMilestoneProgress = useCallback(
    async (milestoneId: string, progress: number) => {
      const currentMilestone = planData.milestones.find((milestone) => milestone.id === milestoneId)
      if (!currentMilestone) {
        return
      }

      try {
        await updateStudyMilestone(milestoneId, {
          title: currentMilestone.title,
          description: currentMilestone.description,
          deadline: currentMilestone.deadline,
          progress,
          subtaskTotal: currentMilestone.subtaskTotal,
          subtaskDone: currentMilestone.subtaskDone,
        })

        await reloadStudyPlan()
        setErrorMessage(null)
      } catch (error: unknown) {
        setErrorMessage(
          error instanceof Error
            ? error.message
            : locale === 'en'
              ? 'Failed to update milestone'
              : '更新里程碑失败',
        )
      }
    },
    [locale, planData.milestones, reloadStudyPlan],
  )

  const deleteMilestoneById = useCallback(async (milestoneId: string) => {
    try {
      await deleteStudyMilestone(milestoneId)
      await reloadStudyPlan()
      setErrorMessage(null)
    } catch (error: unknown) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : locale === 'en'
            ? 'Failed to delete milestone'
            : '删除里程碑失败',
      )
    }
  }, [locale, reloadStudyPlan])

  const saveProfile = useCallback(async (payload: StudyPlanProfile) => {
    try {
      await updateStudyPlanProfile({
        targetSchool: payload.targetSchool,
        targetMajor: payload.targetMajor,
        examSubjects: payload.examSubjects,
        dailyHours: payload.dailyHours,
        currentProgress: payload.currentProgress,
        examDate: payload.examDate,
      })
      syncTargetProfile(payload.targetSchool, payload.targetMajor, payload.examSubjects)
      await reloadStudyPlan()
      setErrorMessage(null)
    } catch (error: unknown) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : locale === 'en'
            ? 'Failed to update profile'
            : '更新全局计划失败',
      )
    }
  }, [locale, reloadStudyPlan])

  const clearPlan = useCallback(async () => {
    const t = getCopy(locale)
    if (!window.confirm(t.studyPlan.clearPlanConfirm)) {
      return
    }

    try {
      await resetStudyPlan()
      clearTargetProfile()
      setSelectedWeekId(null)
      setActiveView('global')
      await reloadStudyPlan()
      setErrorMessage(null)
    } catch (error: unknown) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : locale === 'en'
            ? 'Failed to clear study plan'
            : '清空学习规划失败',
      )
    }
  }, [locale, reloadStudyPlan])

  const savePhase = useCallback(async (payload: Phase, mode: 'create' | 'update') => {
    try {
      const requestPayload = {
        name: payload.name,
        startDate: payload.startDate,
        endDate: payload.endDate,
        goal: payload.goal,
        completionCriteria: payload.completionCriteria,
        progress: payload.progress,
      }

      if (mode === 'create') {
        await createStudyPhase(requestPayload)
      } else {
        await updateStudyPhase(payload.id, requestPayload)
      }

      await reloadStudyPlan()
      setErrorMessage(null)
    } catch (error: unknown) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : locale === 'en'
            ? 'Failed to update stage'
            : '更新阶段失败',
      )
    }
  }, [locale, reloadStudyPlan])

  const deletePhaseById = useCallback(async (phaseId: string) => {
    try {
      await deleteStudyPhase(phaseId)
      await reloadStudyPlan()
      setErrorMessage(null)
    } catch (error: unknown) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : locale === 'en'
            ? 'Failed to delete stage'
            : '删除阶段失败',
      )
    }
  }, [locale, reloadStudyPlan])

  const saveWeek = useCallback(async (payload: WeeklyPlan, mode: 'create' | 'update') => {
    try {
      if (mode === 'create') {
        await createWeeklyPlan({
          phaseId: payload.phaseId,
          weekLabel: payload.weekLabel,
          startDate: payload.startDate,
          endDate: payload.endDate,
          goal: payload.goal,
          focus: payload.focus,
          summary: payload.summary,
          focusSubjects: payload.focusSubjects,
          subjectDistribution: payload.subjectDistribution,
        })
      } else {
        await updateWeeklyPlan(payload.id, {
          phaseId: payload.phaseId,
          weekLabel: payload.weekLabel,
          startDate: payload.startDate,
          endDate: payload.endDate,
          goal: payload.goal,
          focus: payload.focus,
          summary: payload.summary,
          focusSubjects: payload.focusSubjects,
          subjectDistribution: payload.subjectDistribution,
        })
      }
      await reloadStudyPlan()
      setErrorMessage(null)
    } catch (error: unknown) {
      setErrorMessage(
        error instanceof Error
          ? error.message
          : locale === 'en'
            ? 'Failed to update weekly plan'
            : '更新周计划失败',
      )
    }
  }, [locale, reloadStudyPlan])

  // ── Summary metrics derived from existing data ──
  const today = getToday()
  const weekDates = getWeekDates()
  const selectedWeek = useMemo(
    () => planData.weeklyPlans.find((week) => week.id === selectedWeekId) ?? planData.weeklyPlans[0] ?? null,
    [planData.weeklyPlans, selectedWeekId],
  )

  const dailyStats = useMemo(() => {
    const todayTasks = planData.tasks.filter((task) => task.date === today && !isDailyFocusTask(task))
    const completed = todayTasks.filter((task) => task.completed).length
    const totalMin = todayTasks.reduce((sum, task) => sum + (task.duration ?? 0), 0)
    return { total: todayTasks.length, completed, totalMin }
  }, [planData.tasks, today])

  const weeklyStats = useMemo(() => {
    const weekTasks = planData.tasks.filter((task) => weekDates.includes(task.date) && !isDailyFocusTask(task))
    const completed = weekTasks.filter((task) => task.completed).length
    return { total: weekTasks.length, completed }
  }, [planData.tasks, weekDates])

  const globalStats = useMemo(() => {
    const milestones = planData.milestones
    const avgProgress =
      milestones.length > 0
        ? Math.round(milestones.reduce((sum, m) => sum + m.progress, 0) / milestones.length)
        : 0
    const nearestDeadline =
      milestones.length > 0
        ? milestones
            .filter((m) => m.progress < 100)
            .sort((a, b) => a.deadline.localeCompare(b.deadline))[0]?.deadline ?? null
        : null
    return { total: milestones.length, avgProgress, nearestDeadline }
  }, [planData.milestones])

  const overviewCards: {
    key: PlanView
    icon: typeof BarChart3
    label: string
    description: string
    stats: string
  }[] = [
    {
      key: 'daily',
      icon: BarChart3,
      label: t.studyPlan.daily,
      description:
        locale === 'en'
          ? 'Focus on today\'s tasks'
          : '专注于今天的任务',
      stats: `${dailyStats.completed}/${dailyStats.total} · ${dailyStats.totalMin}min`,
    },
    {
      key: 'weekly',
      icon: TrendingUp,
      label: t.studyPlan.weekly,
      description:
        locale === 'en'
          ? 'Plan your study week'
          : '规划你的学习周',
      stats: `${weeklyStats.completed}/${weeklyStats.total}`,
    },
    {
      key: 'global',
      icon: Target,
      label: t.studyPlan.global,
      description:
        locale === 'en'
          ? 'Track long-term milestones'
          : '追踪长期里程碑',
      stats:
        globalStats.total === 0
          ? locale === 'en'
            ? 'No milestones'
            : '暂无里程碑'
          : `${globalStats.avgProgress}%`,
    },
  ]

  return (
    <div className="min-h-screen flex flex-col" ref={containerRef}>
      <PageHeader locale={locale} onLocaleChange={onLocaleChange} onLogout={onLogout} />

      <div className="flex-1 flex flex-col lg:flex-row overflow-hidden">
        {/* ── Left panel: Planning overview ── */}
        <aside className="lg:w-80 xl:w-96 border-b border-border/50 lg:border-b-0 lg:border-r border-border/50 p-4 lg:p-6 lg:overflow-y-auto custom-scrollbar">
          {/* Panel header */}
          <h2 className="text-lg font-semibold tracking-tight mb-1">
            {t.studyPlan.title}
          </h2>
          <p className="text-sm text-muted-foreground mb-5">
            {locale === 'en'
              ? 'Choose a view to get started'
              : '选择一个视图开始'}
          </p>

          {/* Mobile: compact horizontal tabs */}
          <div className="flex lg:hidden gap-2 mb-4">
            {overviewCards.map((card) => (
              <button
                key={card.key}
                onClick={() => setActiveView(card.key)}
                className={`flex items-center gap-2 px-3 py-2 rounded-xl text-xs font-medium transition-all cursor-pointer flex-1 ${
                  activeView === card.key
                    ? 'bg-primary text-primary-foreground'
                    : 'bg-card hover:bg-secondary'
                }`}
              >
                <card.icon className="size-3.5" />
                <span>{card.label}</span>
              </button>
            ))}
          </div>

          {/* Desktop: overview cards */}
          <div className="hidden lg:flex flex-col gap-3">
            {overviewCards.map((card, idx) => {
              const isActive = activeView === card.key
              return (
                <motion.button
                  key={card.key}
                  initial={{ opacity: 0, y: 10 }}
                  animate={{ opacity: 1, y: 0 }}
                  transition={{ delay: idx * 0.08 }}
                  onClick={() => setActiveView(card.key)}
                  className={`text-left p-4 rounded-2xl border transition-all cursor-pointer group ${
                    isActive
                      ? 'bg-primary text-primary-foreground border-primary shadow-elegant'
                      : 'bg-card border-border/50 hover:bg-secondary hover:border-border'
                  }`}
                >
                  <div className="flex items-center gap-3 mb-2">
                    <div
                      className={`p-2 rounded-xl ${
                        isActive
                          ? 'bg-primary-foreground/15'
                          : 'bg-secondary group-hover:bg-background'
                      } transition-colors`}
                    >
                      <card.icon className="size-4" />
                    </div>
                    <span className="text-sm font-semibold">{card.label}</span>
                  </div>
                  <p
                    className={`text-xs leading-relaxed mb-3 ${
                      isActive
                        ? 'text-primary-foreground/70'
                        : 'text-muted-foreground'
                    }`}
                  >
                    {card.description}
                  </p>
                  <span
                    className={`inline-block text-xs font-medium px-2.5 py-1 rounded-lg ${
                      isActive
                        ? 'bg-primary-foreground/15'
                        : 'bg-secondary text-foreground'
                    }`}
                  >
                    {card.stats}
                  </span>
                </motion.button>
              )
            })}

            {/* Quick summary footer */}
            <div className="mt-2 pt-4 border-t border-border/30">
              <p className="text-xs text-muted-foreground leading-relaxed">
                {locale === 'en'
                  ? `${planData.tasks.length} total tasks · ${planData.milestones.length} milestones`
                  : `共 ${planData.tasks.length} 个任务 · ${planData.milestones.length} 个里程碑`}
              </p>
              {planData.profile && (
                <div className="mt-3 rounded-2xl border border-border/40 bg-card px-3 py-3 text-xs text-muted-foreground">
                  <p className="font-medium text-foreground">
                    {planData.profile.targetSchool} · {planData.profile.targetMajor}
                  </p>
                  <p className="mt-1">{planData.profile.examSubjects.join(locale === 'en' ? ', ' : '、')}</p>
                  <p className="mt-1">
                    {locale === 'en'
                      ? `${planData.profile.dailyHours}h per day · exam ${planData.profile.examDate}`
                      : `每天 ${planData.profile.dailyHours} 小时 · 考试日期 ${planData.profile.examDate}`}
                  </p>
                </div>
              )}
            </div>
          </div>
        </aside>

        {/* ── Right panel: Active detail view ── */}
        <main className="flex-1 overflow-y-auto custom-scrollbar p-4 md:p-8">
          {isLoading && (
            <div className="mb-4 rounded-2xl border border-border/50 bg-card px-4 py-3 text-sm text-muted-foreground">
              {locale === 'en' ? 'Loading study plan...' : '正在加载学习计划...'}
            </div>
          )}
          {errorMessage && (
            <div className="mb-4 rounded-2xl border border-destructive/30 bg-destructive/5 px-4 py-3 text-sm text-destructive">
              {errorMessage}
            </div>
          )}
          {/* View header with switching affordance (desktop) */}
          <div className="hidden lg:flex items-center justify-between mb-6">
            <h3 className="text-base font-semibold tracking-tight">
              {overviewCards.find((c) => c.key === activeView)?.label}
            </h3>
            <div className="flex gap-1 bg-secondary/50 rounded-xl p-1">
              {overviewCards.map((card) => (
                <button
                  key={card.key}
                  onClick={() => setActiveView(card.key)}
                  className={`px-3 py-1.5 rounded-lg text-xs font-medium transition-all cursor-pointer ${
                    activeView === card.key
                      ? 'bg-card shadow-elegant text-foreground'
                      : 'text-muted-foreground hover:text-foreground'
                  }`}
                >
                  {card.label}
                </button>
              ))}
            </div>
          </div>

          <AnimatePresence mode="wait">
            {activeView === 'daily' && (
              <motion.div
                key="daily"
                initial={{ opacity: 0, x: 20 }}
                animate={{ opacity: 1, x: 0 }}
                exit={{ opacity: 0, x: -20 }}
                transition={{ duration: 0.2 }}
              >
              <DailyPlanView
                locale={locale}
                tasks={planData.tasks}
                weeklyPlans={planData.weeklyPlans}
                selectedWeekId={selectedWeek?.id ?? null}
                onAddTask={addTask}
                onEditTask={editTask}
                onToggleTask={toggleTask}
                onDeleteTask={deleteTaskById}
                onMoveTask={moveTask}
                />
              </motion.div>
            )}
            {activeView === 'weekly' && (
              <motion.div
                key="weekly"
                initial={{ opacity: 0, x: 20 }}
                animate={{ opacity: 1, x: 0 }}
                exit={{ opacity: 0, x: -20 }}
                transition={{ duration: 0.2 }}
              >
                <WeeklyPlanView
                  locale={locale}
                  tasks={planData.tasks}
                  weeklyPlans={planData.weeklyPlans}
                  selectedWeekId={selectedWeek?.id ?? null}
                  onSelectWeek={setSelectedWeekId}
                  onAddTask={addTask}
                  onToggleTask={toggleTask}
                  onDeleteTask={deleteTaskById}
                  onSaveWeek={saveWeek}
                  phases={planData.phases}
                />
              </motion.div>
            )}
            {activeView === 'global' && (
              <motion.div
                key="global"
                initial={{ opacity: 0, x: 20 }}
                animate={{ opacity: 1, x: 0 }}
                exit={{ opacity: 0, x: -20 }}
                transition={{ duration: 0.2 }}
              >
                <GlobalPlanView
                  locale={locale}
                  phases={planData.phases}
                  milestones={planData.milestones}
                  weeklyPlans={planData.weeklyPlans}
                  profile={planData.profile}
                  onOpenWeek={(weekId) => {
                    setSelectedWeekId(weekId)
                    setActiveView('weekly')
                  }}
                  onSavePhase={savePhase}
                  onDeletePhase={deletePhaseById}
                  onAddMilestone={addMilestone}
                  onUpdateProgress={updateMilestoneProgress}
                  onDeleteMilestone={deleteMilestoneById}
                  onSaveProfile={saveProfile}
                  onClearPlan={clearPlan}
                />
              </motion.div>
            )}
          </AnimatePresence>
        </main>
      </div>
    </div>
  )
}

/* ============ Daily Plan View ============ */
function DailyPlanView({
  locale,
  tasks,
  weeklyPlans,
  selectedWeekId,
  onAddTask,
  onEditTask,
  onToggleTask,
  onDeleteTask,
  onMoveTask,
}: {
  locale: Locale
  tasks: Task[]
  weeklyPlans: WeeklyPlan[]
  selectedWeekId: string | null
  onAddTask: (title: string, date: string, duration?: number, priority?: Priority) => void
  onEditTask: (id: string, payload: { title: string; duration?: number; priority?: Priority }) => void
  onToggleTask: (id: string) => void
  onDeleteTask: (id: string) => void
  onMoveTask: (id: string, date: string) => void
}) {
  const t = getCopy(locale)
  const today = getToday()
  const [showAdd, setShowAdd] = useState(false)
  const [newTitle, setNewTitle] = useState('')
  const [newPriority, setNewPriority] = useState<Priority>('medium')
  const [newDuration, setNewDuration] = useState('')
  const currentWeek = weeklyPlans.find((week) => today >= week.startDate && today <= week.endDate)
  const selectedWeek = weeklyPlans.find((week) => week.id === selectedWeekId) ?? null
  const referenceWeek = currentWeek ?? selectedWeek ?? weeklyPlans[0] ?? null
  const referenceDayIndex = referenceWeek && today >= referenceWeek.startDate && today <= referenceWeek.endDate
    ? Math.max(0, Math.min(6, Math.floor((new Date(`${today}T00:00:00`).getTime() - new Date(`${referenceWeek.startDate}T00:00:00`).getTime()) / (1000 * 60 * 60 * 24))))
    : null
  const fallbackTodayPlan = referenceDayIndex === null ? null : referenceWeek?.dailyPlan?.[referenceDayIndex]

  const todayTasks = tasks
    .filter((task) => task.date === today)
    .sort((a, b) => {
      const priorityOrder = { high: 0, medium: 1, low: 2 }
      const aP = priorityOrder[a.priority ?? 'medium']
      const bP = priorityOrder[b.priority ?? 'medium']
      if (aP !== bP) return aP - bP
      return (a.completed ? 1 : 0) - (b.completed ? 1 : 0)
    })
  const { focusTask: todayFocusTask, actionTasks: todayActionTasks } = splitDailyFocusTasks(todayTasks)
  const mergedTodayFocus = todayFocusTask?.title ?? fallbackTodayPlan?.focus ?? ''
  const fallbackTaskTitles = fallbackTodayPlan?.tasks ?? []
  const existingTaskTitles = new Set(todayActionTasks.map((task) => task.title))
  const missingFallbackTasks = fallbackTaskTitles.filter((title) => !existingTaskTitles.has(title))

  const handleAdd = () => {
    if (!newTitle.trim()) return
    const dur = newDuration ? parseInt(newDuration, 10) : undefined
    onAddTask(newTitle.trim(), today, dur, newPriority)
    setNewTitle('')
    setNewPriority('medium')
    setNewDuration('')
    setShowAdd(false)
  }

  return (
    <div className="max-w-2xl mx-auto">
      <h2 className="text-lg font-semibold tracking-tight mb-1">
        {formatDate(today, locale)}
      </h2>
      <p className="text-sm text-muted-foreground mb-6">
        {locale === 'en'
          ? `${todayActionTasks.filter((t) => t.completed).length}/${todayActionTasks.length} completed`
          : `已完成 ${todayActionTasks.filter((t) => t.completed).length}/${todayActionTasks.length}`}
      </p>

      {mergedTodayFocus && (
        <div className="mb-4 rounded-2xl border border-primary/20 bg-primary/5 p-4">
          <p className="text-xs font-medium text-primary">{locale === 'en' ? 'Today focus' : '今日主线'}</p>
          <p className="mt-2 text-sm font-semibold text-foreground">{mergedTodayFocus}</p>
        </div>
      )}

      {/* Add task button */}
      {!showAdd && (
        <motion.button
          whileHover={{ scale: 1.02 }}
          whileTap={{ scale: 0.98 }}
          onClick={() => setShowAdd(true)}
          className="w-full flex items-center justify-center gap-2 px-4 py-3 mb-4 rounded-2xl border-2 border-dashed border-border/60 text-sm text-muted-foreground hover:text-foreground hover:border-border transition-colors cursor-pointer"
        >
          <Plus className="size-4" />
          {t.studyPlan.addTask}
        </motion.button>
      )}

      {/* Add task form */}
      <AnimatePresence>
        {showAdd && (
          <motion.div
            initial={{ opacity: 0, height: 0 }}
            animate={{ opacity: 1, height: 'auto' }}
            exit={{ opacity: 0, height: 0 }}
            className="mb-4 overflow-hidden"
          >
            <div className="bg-card rounded-2xl border border-border/50 shadow-elegant p-4 space-y-3">
              <input
                type="text"
                value={newTitle}
                onChange={(e) => setNewTitle(e.target.value)}
                onKeyDown={(e) => e.key === 'Enter' && handleAdd()}
                placeholder={t.studyPlan.addTaskPlaceholder}
                autoFocus
                className="w-full px-3 py-2 text-sm bg-secondary rounded-xl outline-none"
              />
              <div className="flex gap-2 flex-wrap">
                {/* Priority selector */}
                <select
                  value={newPriority}
                  onChange={(e) => setNewPriority(e.target.value as Priority)}
                  className="px-3 py-1.5 text-xs bg-secondary rounded-lg outline-none cursor-pointer"
                >
                  <option value="high">{t.studyPlan.high}</option>
                  <option value="medium">{t.studyPlan.medium}</option>
                  <option value="low">{t.studyPlan.low}</option>
                </select>
                {/* Duration */}
                <input
                  type="number"
                  value={newDuration}
                  onChange={(e) => setNewDuration(e.target.value)}
                  placeholder={t.studyPlan.duration + ' (min)'}
                  min={1}
                  className="w-28 px-3 py-1.5 text-xs bg-secondary rounded-lg outline-none"
                />
              </div>
              <div className="flex gap-2">
                <button
                  onClick={handleAdd}
                  className="flex items-center gap-1 px-3 py-1.5 bg-primary text-primary-foreground rounded-lg text-xs font-medium cursor-pointer"
                >
                  <Check className="size-3" />
                  {t.common.confirm}
                </button>
                <button
                  onClick={() => setShowAdd(false)}
                  className="px-3 py-1.5 bg-secondary rounded-lg text-xs cursor-pointer"
                >
                  {t.common.cancel}
                </button>
              </div>
            </div>
          </motion.div>
        )}
      </AnimatePresence>

      {/* Task list */}
      <div className="space-y-2">
        {todayActionTasks.map((task) => (
          <TaskItem
            key={task.id}
            task={task}
            locale={locale}
            onEdit={(payload) => onEditTask(task.id, payload)}
            onToggle={() => onToggleTask(task.id)}
            onDelete={() => onDeleteTask(task.id)}
            onMoveTomorrow={() => {
              const d = new Date(`${task.date}T00:00:00`)
              d.setDate(d.getDate() + 1)
              onMoveTask(task.id, `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`)
            }}
          />
        ))}
        {missingFallbackTasks.map((taskTitle) => (
          <div key={taskTitle} className="rounded-2xl border border-border/50 bg-card px-4 py-3 text-sm text-muted-foreground shadow-elegant">
            {taskTitle}
          </div>
        ))}
        {todayActionTasks.length === 0 && missingFallbackTasks.length === 0 && !showAdd && !mergedTodayFocus && (
          <p className="text-sm text-muted-foreground text-center py-8">
            {t.studyPlan.noTasks}
          </p>
        )}
      </div>
    </div>
  )
}

/* ============ Weekly Plan View ============ */
function WeeklyPlanView({
  locale,
  tasks,
  weeklyPlans,
  phases,
  selectedWeekId,
  onSelectWeek,
  onAddTask,
  onToggleTask,
  onDeleteTask,
  onSaveWeek,
}: {
  locale: Locale
  tasks: Task[]
  weeklyPlans: WeeklyPlan[]
  phases: Phase[]
  selectedWeekId: string | null
  onSelectWeek: (weekId: string) => void
  onAddTask: (title: string, date: string) => void
  onToggleTask: (id: string) => void
  onDeleteTask: (id: string) => void
  onSaveWeek: (payload: WeeklyPlan, mode: 'create' | 'update') => void
}) {
  const t = getCopy(locale)
  const today = getToday()
  const selectedWeek = weeklyPlans.find((week) => week.id === selectedWeekId) ?? weeklyPlans[0] ?? null
  const weekDates = selectedWeek
    ? Array.from({ length: 7 }, (_, index) => {
        const start = new Date(`${selectedWeek.startDate}T00:00:00`)
        start.setDate(start.getDate() + index)
        return `${start.getFullYear()}-${String(start.getMonth() + 1).padStart(2, '0')}-${String(start.getDate()).padStart(2, '0')}`
      })
    : getWeekDates()
  const [addingForDate, setAddingForDate] = useState<string | null>(null)
  const [newTitle, setNewTitle] = useState('')
  const [editingWeek, setEditingWeek] = useState<WeeklyPlan | null>(null)
  const [isCreatingWeek, setIsCreatingWeek] = useState(false)
  const selectedWeekDailyPlan = normalizeWeekDailyPlan(weekDates, selectedWeek?.dailyPlan, tasks, locale)

  const handleAdd = (date: string) => {
    if (!newTitle.trim()) return
    onAddTask(newTitle.trim(), date)
    setNewTitle('')
    setAddingForDate(null)
  }

  return (
    <div className="max-w-6xl mx-auto">
      <h2 className="text-lg font-semibold tracking-tight mb-6">
        {locale === 'en'
          ? `Week of ${formatShortDate(weekDates[0], locale)} – ${formatShortDate(weekDates[6], locale)}`
          : `${formatShortDate(weekDates[0], locale)} — ${formatShortDate(weekDates[6], locale)}`}
      </h2>

      {weeklyPlans.length > 0 && (
        <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4 mb-6">
          {weeklyPlans.map((weeklyPlan) => (
            <div
              key={weeklyPlan.id}
              role="button"
              tabIndex={0}
              onClick={() => onSelectWeek(weeklyPlan.id)}
              onKeyDown={(event) => {
                if (event.key === 'Enter' || event.key === ' ') {
                  event.preventDefault()
                  onSelectWeek(weeklyPlan.id)
                }
              }}
              className={`rounded-2xl border p-4 shadow-elegant text-left transition-colors cursor-pointer ${
                weeklyPlan.id === selectedWeek?.id
                  ? 'border-primary/50 bg-primary/5'
                  : 'border-border/50 bg-card hover:border-primary/30'
              }`}
            >
              <p className="text-xs text-primary font-medium">{weeklyPlan.weekLabel}</p>
              <h3 className="mt-2 text-sm font-semibold">{weeklyPlan.goal}</h3>
              <p className="mt-2 text-xs text-muted-foreground">{weeklyPlan.startDate} - {weeklyPlan.endDate}</p>
              <p className="mt-2 text-[11px] text-muted-foreground">{weeklyPlan.subjectDistribution}</p>
              <p className="mt-3 text-xs leading-5 text-muted-foreground">{weeklyPlan.summary}</p>
              <p className="mt-3 text-[11px] text-muted-foreground">{weeklyPlan.progress}% · {weeklyPlan.status}</p>
            </div>
          ))}
        </div>
      )}

      {selectedWeek && (
        <div className="mb-4 rounded-2xl border border-border/50 bg-card p-4 shadow-elegant">
          <div className="flex items-start justify-between gap-4">
            <div>
              <p className="text-xs font-medium text-primary">{selectedWeek.weekLabel}</p>
              <h3 className="mt-1 text-sm font-semibold">{selectedWeek.goal}</h3>
              <p className="mt-2 text-xs text-muted-foreground">{selectedWeek.focus}</p>
              <div className="mt-3 flex flex-wrap gap-2">
                {selectedWeek.focusSubjects.map((subject) => (
                  <span key={subject} className="rounded-full bg-secondary px-2.5 py-1 text-[11px] text-muted-foreground">
                    {subject}
                  </span>
                ))}
              </div>
            </div>
            <div className="text-right text-xs text-muted-foreground">
              <p>{selectedWeek.progress}%</p>
              <p className="mt-1">{selectedWeek.startDate} - {selectedWeek.endDate}</p>
              <button
                type="button"
                onClick={() => {
                  setIsCreatingWeek(false)
                  setEditingWeek(selectedWeek)
                }}
                className="mt-3 rounded-lg bg-secondary px-3 py-1 text-[11px] text-foreground"
              >
                {locale === 'en' ? 'Edit week' : '编辑本周'}
              </button>
            </div>
          </div>
            <div className="mt-4 grid gap-2 md:grid-cols-2 xl:grid-cols-4">
              {selectedWeekDailyPlan.map((day, index) => (
                <div key={`${day.dayLabel}-${index}`} className="rounded-xl bg-secondary/60 px-3 py-2">
                  <p className="text-[11px] font-medium text-foreground">{day.dayLabel}</p>
                  <p className="mt-1 text-[11px] text-muted-foreground">
                    {day.tasks.length > 0
                      ? `${day.tasks.length}${locale === 'en' ? ' tasks' : ' 个任务'}`
                      : (locale === 'en' ? 'No tasks yet' : '当天暂未安排任务')}
                  </p>
                  {day.focus && <p className="mt-2 text-xs font-medium text-foreground">{day.focus}</p>}
                  <div className="mt-1 space-y-1">
                    {day.tasks.map((task) => <p key={`${day.dayLabel}-${task}`} className="text-xs text-muted-foreground">- {task}</p>)}
                  </div>
                </div>
              ))}
            </div>
        </div>
      )}

      <div className="mb-6 flex justify-end">
        <button
          type="button"
          onClick={() => {
            setEditingWeek(null)
            setIsCreatingWeek((prev) => !prev)
          }}
          className="rounded-xl bg-secondary px-4 py-2 text-xs font-medium text-foreground"
        >
          {isCreatingWeek ? (locale === 'en' ? 'Cancel new week' : '取消新增周计划') : (locale === 'en' ? 'Add future week' : '新增未来周计划')}
        </button>
      </div>

      {(editingWeek || isCreatingWeek) && (
        <WeekEditorCard
          locale={locale}
          phases={phases}
          value={editingWeek ?? {
            id: 'draft-week',
            phaseId: phases[0]?.id,
            weekIndex: weeklyPlans.length + 1,
            weekLabel: locale === 'en' ? `Week ${weeklyPlans.length + 1}` : `第${weeklyPlans.length + 1}周`,
            startDate: weekDates[0],
            endDate: weekDates[6],
            goal: '',
            focus: '',
            summary: '',
            focusSubjects: [],
            subjectDistribution: '',
            progress: 0,
            status: 'NOT_STARTED',
          }}
          onCancel={() => {
            setEditingWeek(null)
            setIsCreatingWeek(false)
          }}
          onSave={(value) => {
            onSaveWeek(value, editingWeek ? 'update' : 'create')
            setEditingWeek(null)
            setIsCreatingWeek(false)
          }}
        />
      )}

      <div className="grid grid-cols-2 md:grid-cols-4 lg:grid-cols-7 gap-3">
        {weekDates.map((date) => {
          const { focusTask, actionTasks: dayTasks } = splitDailyFocusTasks(getTasksForDate(tasks, date))
          const isToday = date === today
          const completedCount = dayTasks.filter((task) => task.completed).length

          return (
            <div
              key={date}
              className={`rounded-2xl border p-3 min-h-[160px] flex flex-col ${
                isToday
                  ? 'border-primary/50 bg-primary/5 shadow-elegant'
                  : 'border-border/50 bg-card'
              }`}
            >
              <div className="flex items-center justify-between mb-2">
                <span
                  className={`text-xs font-medium ${isToday ? 'text-primary' : 'text-muted-foreground'}`}
                >
                  {formatShortDate(date, locale)}
                </span>
                {dayTasks.length > 0 && (
                  <span className="text-[10px] text-muted-foreground">
                    {completedCount}/{dayTasks.length}
                  </span>
                )}
              </div>

              <div className="flex-1 space-y-1 overflow-y-auto">
                {focusTask && (
                  <div className="rounded-lg bg-primary/8 px-2 py-1.5">
                    <p className="text-[10px] font-medium text-primary">{locale === 'en' ? 'Focus' : '主线'}</p>
                    <p className="mt-1 text-xs text-foreground">{focusTask.title}</p>
                  </div>
                )}
                {dayTasks.map((task) => (
                  <div
                    key={task.id}
                    className={`group flex items-center gap-1 rounded-lg px-2 py-1 transition-colors ${
                      task.completed ? 'opacity-50' : 'hover:bg-secondary'
                    }`}
                  >
                    <button
                      type="button"
                      onClick={() => onToggleTask(task.id)}
                      className={`min-w-0 flex-1 text-left text-xs cursor-pointer ${
                        task.completed ? 'line-through' : ''
                      }`}
                    >
                      {task.completed ? '✓ ' : '○ '}{task.title}
                    </button>
                    <button
                      type="button"
                      onClick={(event) => {
                        event.preventDefault()
                        event.stopPropagation()
                        onDeleteTask(task.id)
                      }}
                      className="rounded-md p-1 text-muted-foreground opacity-0 transition-opacity hover:bg-destructive/10 hover:text-destructive group-hover:opacity-100"
                      aria-label={locale === 'en' ? 'Delete task' : '删除任务'}
                    >
                      <Trash2 className="size-3" />
                    </button>
                  </div>
                ))}
              </div>

              <div className="mt-2 pt-2 border-t border-border/30">
                {addingForDate === date ? (
                  <div className="space-y-1">
                    <input
                      type="text"
                      value={newTitle}
                      onChange={(e) => setNewTitle(e.target.value)}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter') handleAdd(date)
                        if (e.key === 'Escape') setAddingForDate(null)
                      }}
                      placeholder={t.studyPlan.addTask}
                      autoFocus
                      className="w-full px-2 py-1 text-xs bg-secondary rounded-lg outline-none"
                    />
                    <div className="flex gap-1">
                      <button
                        onClick={() => handleAdd(date)}
                        className="px-2 py-0.5 bg-primary text-primary-foreground rounded text-[10px] cursor-pointer"
                      >
                        ✓
                      </button>
                      <button
                        onClick={() => setAddingForDate(null)}
                        className="px-2 py-0.5 bg-secondary rounded text-[10px] cursor-pointer"
                      >
                        ✕
                      </button>
                    </div>
                  </div>
                ) : (
                  <button
                    onClick={() => setAddingForDate(date)}
                    className="w-full text-center text-[10px] text-muted-foreground hover:text-foreground transition-colors cursor-pointer"
                  >
                    <Plus className="size-3 inline-block" />
                  </button>
                )}
              </div>
            </div>
          )
        })}
      </div>
    </div>
  )
}

/* ============ Global Plan View ============ */
function GlobalPlanView({
  locale,
  phases,
  milestones,
  weeklyPlans,
  profile,
  onOpenWeek,
  onSavePhase,
  onDeletePhase,
  onAddMilestone,
  onUpdateProgress,
  onDeleteMilestone,
  onSaveProfile,
  onClearPlan,
}: {
  locale: Locale
  phases: Phase[]
  milestones: Milestone[]
  weeklyPlans: WeeklyPlan[]
  profile: StudyPlanProfile | null
  onOpenWeek: (weekId: string) => void
  onSavePhase: (payload: Phase, mode: 'create' | 'update') => void
  onDeletePhase: (phaseId: string) => void
  onAddMilestone: (title: string, description: string, deadline: string) => void
  onUpdateProgress: (id: string, progress: number) => void
  onDeleteMilestone: (id: string) => void
  onSaveProfile: (payload: StudyPlanProfile) => void
  onClearPlan: () => void
}) {
  const t = getCopy(locale)
  const [showAdd, setShowAdd] = useState(false)
  const [newTitle, setNewTitle] = useState('')
  const [newDesc, setNewDesc] = useState('')
  const [newDeadline, setNewDeadline] = useState('')
  const [editingProfile, setEditingProfile] = useState(false)
  const [editingPhase, setEditingPhase] = useState<Phase | null>(null)
  const [isCreatingPhase, setIsCreatingPhase] = useState(false)

  const sortedMilestones = [...milestones].sort((a, b) =>
    a.deadline.localeCompare(b.deadline),
  )
  const sortedPhases = [...phases].sort((a, b) => a.sortOrder - b.sortOrder)

  const handleAdd = () => {
    if (!newTitle.trim() || !newDeadline) return
    onAddMilestone(newTitle.trim(), newDesc.trim(), newDeadline)
    setNewTitle('')
    setNewDesc('')
    setNewDeadline('')
    setShowAdd(false)
  }

  return (
    <div className="max-w-2xl mx-auto">
      <h2 className="text-lg font-semibold tracking-tight mb-6">
        {t.studyPlan.global}
      </h2>

      {(profile || editingProfile) && (
        <div className="mb-6 rounded-2xl border border-border/50 bg-card p-4 shadow-elegant">
          {editingProfile ? (
            <ProfileEditorCard
              locale={locale}
              profile={profile ?? createDraftProfile()}
              onCancel={() => setEditingProfile(false)}
              onSave={(value) => {
                onSaveProfile(value)
                setEditingProfile(false)
              }}
            />
          ) : (
            <>
              <div className="flex items-start justify-between gap-4">
                <div>
                  <p className="text-sm font-semibold tracking-tight">{profile?.targetSchool} · {profile?.targetMajor}</p>
                  <p className="mt-2 text-xs text-muted-foreground">{profile?.examSubjects.join(locale === 'en' ? ', ' : '、')}</p>
                  <p className="mt-2 text-[11px] font-medium text-muted-foreground">{t.studyPlan.motto}</p>
                  <p className="mt-1 text-xs text-muted-foreground">{normalizeMotto(profile?.currentProgress) || t.studyPlan.mottoPlaceholder}</p>
                </div>
                <div className="flex flex-wrap justify-end gap-2">
                  <button
                    type="button"
                    onClick={() => setEditingProfile(true)}
                    className="rounded-lg bg-secondary px-3 py-1 text-[11px] text-foreground"
                  >
                    {locale === 'en' ? 'Edit global plan' : '编辑全局计划'}
                  </button>
                  <button
                    type="button"
                    onClick={onClearPlan}
                    className="rounded-lg bg-destructive/10 px-3 py-1 text-[11px] text-destructive"
                  >
                    {t.studyPlan.clearPlan}
                  </button>
                </div>
              </div>
            </>
          )}
        </div>
      )}

      {!profile && !editingProfile && (
        <div className="mb-6 rounded-2xl border border-dashed border-border/60 bg-card p-4 shadow-elegant">
          <div className="flex items-start justify-between gap-4">
            <div>
              <p className="text-sm font-semibold tracking-tight">{locale === 'en' ? 'Create your global plan' : '先补全全局计划信息'}</p>
              <p className="mt-2 text-xs text-muted-foreground">
                {locale === 'en' ? 'You can start from target school, major, subjects, and exam date.' : '可以先填写目标院校、专业、考试科目和考试日期，后续阶段与周计划都能直接衔接。'}
              </p>
            </div>
            <button
              type="button"
              onClick={() => setEditingProfile(true)}
              className="rounded-lg bg-primary px-3 py-1 text-[11px] text-primary-foreground"
            >
              {locale === 'en' ? 'Create global plan' : '创建全局计划'}
            </button>
          </div>
        </div>
      )}

      <div className="mb-8">
        <div className="mb-4 flex items-center justify-between gap-3">
          <div>
            <h3 className="text-base font-semibold tracking-tight">{t.studyPlan.phases}</h3>
            <p className="mt-1 text-xs text-muted-foreground">
              {locale === 'en' ? 'Manage long-term stages directly.' : '直接维护全局阶段。'}
            </p>
          </div>
          <button
            type="button"
            onClick={() => {
              setEditingPhase(null)
              setIsCreatingPhase((prev) => !prev)
            }}
            className="rounded-xl bg-secondary px-4 py-2 text-xs font-medium text-foreground"
          >
            {isCreatingPhase ? t.common.cancel : t.studyPlan.addPhase}
          </button>
        </div>

        {(editingPhase || isCreatingPhase) && (
          <PhaseEditorCard
            locale={locale}
            value={editingPhase ?? {
              id: 'draft-phase',
              name: '',
              startDate: getToday(),
              endDate: getToday(),
              goal: '',
              completionCriteria: '',
              sortOrder: sortedPhases.length + 1,
              progress: 0,
              sourceType: 'MANUAL',
            }}
            onCancel={() => {
              setEditingPhase(null)
              setIsCreatingPhase(false)
            }}
            onSave={(value) => {
              onSavePhase(value, editingPhase ? 'update' : 'create')
              setEditingPhase(null)
              setIsCreatingPhase(false)
            }}
          />
        )}

        <div className="space-y-3">
          {sortedPhases.map((phase) => {
            const linkedWeeks = weeklyPlans.filter((week) => week.phaseId === phase.id)

            return (
              <div key={phase.id} className="rounded-2xl border border-border/50 bg-card p-4 shadow-elegant">
                <div className="flex items-start justify-between gap-4">
                  <div>
                    <p className="text-xs font-medium text-primary">#{phase.sortOrder}</p>
                    <h4 className="mt-1 text-sm font-semibold tracking-tight">{phase.name}</h4>
                    <p className="mt-2 text-xs text-muted-foreground">{phase.startDate} - {phase.endDate}</p>
                  </div>
                  <div className="flex gap-2">
                    <button
                      type="button"
                      onClick={() => {
                        setIsCreatingPhase(false)
                        setEditingPhase(phase)
                      }}
                      className="rounded-lg bg-secondary px-3 py-1 text-[11px] text-foreground"
                    >
                      {t.studyPlan.editPhase}
                    </button>
                    <button
                      type="button"
                      onClick={() => onDeletePhase(phase.id)}
                      className="rounded-lg bg-destructive/10 px-3 py-1 text-[11px] text-destructive"
                    >
                      {t.common.delete}
                    </button>
                  </div>
                </div>

                <p className="mt-3 text-sm text-foreground">{phase.goal}</p>
                <p className="mt-2 text-xs text-muted-foreground">{phase.completionCriteria}</p>

                <div className="mt-3 flex flex-wrap items-center gap-2 text-[11px] text-muted-foreground">
                  <span className="rounded-full bg-secondary px-2.5 py-1">{phase.progress}%</span>
                  {linkedWeeks.map((week) => (
                    <button
                      key={week.id}
                      type="button"
                      onClick={() => onOpenWeek(week.id)}
                      className="rounded-full bg-primary/10 px-3 py-1 text-primary transition-colors hover:bg-primary/20"
                    >
                      {week.weekLabel}
                    </button>
                  ))}
                </div>
              </div>
            )
          })}

          {sortedPhases.length === 0 && !isCreatingPhase && !editingPhase && (
            <p className="rounded-2xl border border-border/50 bg-card py-8 text-center text-sm text-muted-foreground">
              {t.studyPlan.noPhases}
            </p>
          )}
        </div>
      </div>

      <h3 className="text-base font-semibold tracking-tight mb-4">
        {t.studyPlan.milestones}
      </h3>

      {!showAdd && (
        <motion.button
          whileHover={{ scale: 1.02 }}
          whileTap={{ scale: 0.98 }}
          onClick={() => setShowAdd(true)}
          className="w-full flex items-center justify-center gap-2 px-4 py-3 mb-6 rounded-2xl border-2 border-dashed border-border/60 text-sm text-muted-foreground hover:text-foreground hover:border-border transition-colors cursor-pointer"
        >
          <Plus className="size-4" />
          {t.studyPlan.addMilestone}
        </motion.button>
      )}

      <AnimatePresence>
        {showAdd && (
          <motion.div
            initial={{ opacity: 0, height: 0 }}
            animate={{ opacity: 1, height: 'auto' }}
            exit={{ opacity: 0, height: 0 }}
            className="mb-6 overflow-hidden"
          >
            <div className="bg-card rounded-2xl border border-border/50 shadow-elegant p-4 space-y-3">
              <div>
                <label className="text-xs font-medium text-muted-foreground mb-1 block">
                  {t.studyPlan.milestoneTitle}
                </label>
                <input
                  type="text"
                  value={newTitle}
                  onChange={(e) => setNewTitle(e.target.value)}
                  placeholder={t.studyPlan.milestoneTitlePlaceholder}
                  autoFocus
                  className="w-full px-3 py-2 text-sm bg-secondary rounded-xl outline-none"
                />
              </div>
              <div>
                <label className="text-xs font-medium text-muted-foreground mb-1 block">
                  {t.studyPlan.milestoneDesc}
                </label>
                <textarea
                  value={newDesc}
                  onChange={(e) => setNewDesc(e.target.value)}
                  placeholder={t.studyPlan.milestoneDescPlaceholder}
                  rows={2}
                  className="w-full px-3 py-2 text-sm bg-secondary rounded-xl outline-none resize-none"
                />
              </div>
              <div>
                <label className="text-xs font-medium text-muted-foreground mb-1 block">
                  {t.studyPlan.milestoneDeadline}
                </label>
                <input
                  type="date"
                  value={newDeadline}
                  onChange={(e) => setNewDeadline(e.target.value)}
                  className="w-full px-3 py-2 text-sm bg-secondary rounded-xl outline-none"
                />
              </div>
              <div className="flex gap-2">
                <button
                  onClick={handleAdd}
                  className="flex items-center gap-1 px-3 py-1.5 bg-primary text-primary-foreground rounded-lg text-xs font-medium cursor-pointer"
                >
                  <Check className="size-3" />
                  {t.common.confirm}
                </button>
                <button
                  onClick={() => setShowAdd(false)}
                  className="px-3 py-1.5 bg-secondary rounded-lg text-xs cursor-pointer"
                >
                  {t.common.cancel}
                </button>
              </div>
            </div>
          </motion.div>
        )}
      </AnimatePresence>

      {/* Timeline */}
      <div className="relative pl-6 space-y-4">
        {/* Timeline line */}
        <div className="absolute left-[11px] top-2 bottom-2 w-px bg-border" />

        {sortedMilestones.map((milestone) => {
          const daysRemaining = getDaysRemaining(milestone.deadline)
          const isOverdue = daysRemaining < 0
          const relatedPhase = phases.find((phase) => phase.id === milestone.id)
          const relatedWeeks = weeklyPlans.filter((week) => week.phaseId === milestone.id)

          return (
            <motion.div
              key={milestone.id}
              initial={{ opacity: 0, x: 10 }}
              animate={{ opacity: 1, x: 0 }}
              className="relative group"
            >
              {/* Timeline dot */}
              <div
                className={`absolute -left-6 top-3 w-[9px] h-[9px] rounded-full border-2 ${
                  isOverdue
                    ? 'border-destructive bg-destructive/20'
                    : milestone.progress >= 100
                      ? 'border-emerald-500 bg-emerald-500'
                      : 'border-primary bg-background'
                }`}
              />

              <div className="bg-card rounded-2xl border border-border/50 shadow-elegant p-4">
                <div className="flex items-start justify-between mb-2">
                  <div className="flex-1">
                    <h3 className="text-sm font-semibold tracking-tight">
                      {milestone.title}
                    </h3>
                    {milestone.description && (
                      <p className="text-xs text-muted-foreground mt-1">
                        {milestone.description}
                      </p>
                    )}
                  </div>
                  <button
                    onClick={() => onDeleteMilestone(milestone.id)}
                    className="opacity-0 group-hover:opacity-100 transition-opacity p-1 rounded-lg hover:bg-destructive/10 hover:text-destructive"
                  >
                    <X className="size-3.5" />
                  </button>
                </div>

                {/* Progress bar */}
                <div className="space-y-1.5 mt-3">
                  <div className="flex items-center justify-between text-xs">
                    <input
                      type="range"
                      min={0}
                      max={100}
                      value={milestone.progress}
                      onChange={(e) =>
                        onUpdateProgress(milestone.id, parseInt(e.target.value, 10))
                      }
                      className="flex-1 h-1.5 appearance-auto bg-secondary rounded-full cursor-pointer mr-3"
                    />
                    <span className="font-medium w-8 text-right">
                      {milestone.progress}%
                    </span>
                  </div>
                </div>

                <div className="flex items-center gap-3 mt-2 text-[11px] text-muted-foreground">
                  <span
                    className={
                      isOverdue ? 'text-destructive font-medium' : ''
                    }
                  >
                    {isOverdue
                      ? `${t.studyPlan.overdue} (${Math.abs(daysRemaining)}${locale === 'en' ? 'd' : '天'})`
                      : `${daysRemaining} ${t.studyPlan.daysLeft}`}
                  </span>
                </div>

                {relatedPhase && (
                  <div className="mt-3 rounded-xl bg-secondary/60 px-3 py-2 text-[11px] text-muted-foreground">
                    <p>{relatedPhase.startDate} - {relatedPhase.endDate}</p>
                    <p className="mt-1">{relatedPhase.completionCriteria}</p>
                  </div>
                )}

                {relatedWeeks.length > 0 && (
                  <div className="mt-3 flex flex-wrap gap-2">
                    {relatedWeeks.map((week) => (
                      <button
                        key={week.id}
                        type="button"
                        onClick={() => onOpenWeek(week.id)}
                        className="rounded-full bg-primary/10 px-3 py-1 text-[11px] text-primary transition-colors hover:bg-primary/20"
                      >
                        {week.weekLabel}
                      </button>
                    ))}
                  </div>
                )}
              </div>
            </motion.div>
          )
        })}

        {sortedMilestones.length === 0 && !showAdd && (
          <p className="text-sm text-muted-foreground text-center py-8">
            {t.studyPlan.noMilestones}
          </p>
        )}
      </div>
    </div>
  )
}

/* ============ Task Item Component ============ */
function TaskItem({
  task,
  locale,
  onEdit,
  onToggle,
  onDelete,
  onMoveTomorrow,
}: {
  task: Task
  locale: Locale
  onEdit: (payload: { title: string; duration?: number; priority?: Priority }) => void
  onToggle: () => void
  onDelete: () => void
  onMoveTomorrow: () => void
}) {
  const t = getCopy(locale)
  const [isEditing, setIsEditing] = useState(false)
  const [draftTitle, setDraftTitle] = useState(task.title)
  const [draftDuration, setDraftDuration] = useState(task.duration ? String(task.duration) : '')
  const [draftPriority, setDraftPriority] = useState<Priority>(task.priority ?? 'medium')

  useEffect(() => {
    setDraftTitle(task.title)
    setDraftDuration(task.duration ? String(task.duration) : '')
    setDraftPriority(task.priority ?? 'medium')
  }, [task.duration, task.priority, task.title])

  const handleSave = () => {
    const title = draftTitle.trim()
    if (!title) {
      return
    }

    onEdit({
      title,
      duration: draftDuration ? parseInt(draftDuration, 10) : undefined,
      priority: draftPriority,
    })
    setIsEditing(false)
  }

  return (
    <motion.div
      layout
      className={`px-4 py-3 bg-card rounded-xl border border-border/50 group hover:shadow-elegant transition-shadow ${
        task.completed ? 'opacity-50' : ''
      }`}
    >
      {isEditing ? (
        <div className="space-y-3">
          <input
            value={draftTitle}
            onChange={(e) => setDraftTitle(e.target.value)}
            className="w-full rounded-xl bg-secondary px-3 py-2 text-sm outline-none"
            autoFocus
          />
          <div className="flex flex-wrap gap-2">
            <select
              value={draftPriority}
              onChange={(e) => setDraftPriority(e.target.value as Priority)}
              className="rounded-lg bg-secondary px-3 py-2 text-xs outline-none"
            >
              <option value="high">{t.studyPlan.high}</option>
              <option value="medium">{t.studyPlan.medium}</option>
              <option value="low">{t.studyPlan.low}</option>
            </select>
            <input
              type="number"
              min={1}
              value={draftDuration}
              onChange={(e) => setDraftDuration(e.target.value)}
              placeholder={t.studyPlan.duration + ' (min)'}
              className="w-32 rounded-lg bg-secondary px-3 py-2 text-xs outline-none"
            />
          </div>
          <div className="flex gap-2">
            <button type="button" onClick={handleSave} className="rounded-lg bg-primary px-3 py-1.5 text-xs font-medium text-primary-foreground">
              {locale === 'en' ? 'Save' : '保存'}
            </button>
            <button
              type="button"
              onClick={() => {
                setDraftTitle(task.title)
                setDraftDuration(task.duration ? String(task.duration) : '')
                setDraftPriority(task.priority ?? 'medium')
                setIsEditing(false)
              }}
              className="rounded-lg bg-secondary px-3 py-1.5 text-xs"
            >
              {t.common.cancel}
            </button>
          </div>
        </div>
      ) : (
        <div className="flex items-start gap-3">
          <button
            onClick={onToggle}
            className={`flex-shrink-0 w-5 h-5 rounded-md border-2 flex items-center justify-center transition-colors cursor-pointer mt-0.5 ${
              task.completed
                ? 'bg-primary border-primary text-primary-foreground'
                : 'border-border hover:border-primary'
            }`}
          >
            {task.completed && <Check className="size-3" />}
          </button>

          <div className="flex-1 min-w-0">
            <span
              className={`text-sm ${task.completed ? 'line-through text-muted-foreground' : ''}`}
            >
              {task.title}
            </span>

            <div className="flex flex-wrap items-center gap-2 mt-1.5">
              {task.priority && (
                <span
                  className={`text-[10px] font-medium px-2 py-0.5 rounded-full ${priorityColors[task.priority]}`}
                >
                  {t.studyPlan[task.priority]}
                </span>
              )}

              {task.duration && (
                <span className="text-[10px] text-muted-foreground">
                  {task.duration}min
                </span>
              )}

              <span className="hidden sm:inline opacity-0 group-hover:opacity-100 transition-opacity">
                <button
                  type="button"
                  onClick={() => setIsEditing(true)}
                  className="rounded-lg px-2 py-1 text-[10px] text-muted-foreground hover:bg-secondary"
                >
                  {locale === 'en' ? 'Edit' : '编辑'}
                </button>

                <button
                  onClick={onMoveTomorrow}
                  className="rounded-lg px-2 py-1 text-[10px] text-muted-foreground hover:bg-secondary"
                >
                  {locale === 'en' ? 'Tomorrow' : '明天'}
                </button>
              </span>

              <span className="sm:hidden inline-flex items-center gap-1">
                <button
                  type="button"
                  onClick={() => setIsEditing(true)}
                  className="rounded-lg px-2 py-1 text-[10px] text-muted-foreground hover:bg-secondary"
                >
                  {locale === 'en' ? 'Edit' : '编辑'}
                </button>

                <button
                  onClick={onMoveTomorrow}
                  className="rounded-lg px-2 py-1 text-[10px] text-muted-foreground hover:bg-secondary"
                >
                  {locale === 'en' ? 'Tomorrow' : '明天'}
                </button>
              </span>
            </div>
          </div>

          <button
            onClick={onDelete}
            className="opacity-0 group-hover:opacity-100 transition-opacity p-1 rounded-lg hover:bg-destructive/10 hover:text-destructive sm:flex-shrink-0"
          >
            <Trash2 className="size-3.5" />
          </button>
        </div>
      )}
    </motion.div>
  )
}

function ProfileEditorCard({ locale, profile, onCancel, onSave }: { locale: Locale; profile: StudyPlanProfile; onCancel: () => void; onSave: (value: StudyPlanProfile) => void }) {
  const t = getCopy(locale)
  const [draft, setDraft] = useState({ ...profile, currentProgress: normalizeMotto(profile.currentProgress) })
  const [examSubjectsInput, setExamSubjectsInput] = useState(profile.examSubjects.join(locale === 'en' ? ', ' : '、'))

  return (
    <div className="space-y-3">
      <div className="grid gap-3 md:grid-cols-2">
        <input value={draft.targetSchool} onChange={(e) => setDraft({ ...draft, targetSchool: e.target.value })} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
        <input value={draft.targetMajor} onChange={(e) => setDraft({ ...draft, targetMajor: e.target.value })} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
      </div>
      <div className="grid gap-3 md:grid-cols-2">
        <input
          value={examSubjectsInput}
          onChange={(e) => {
            const nextValue = e.target.value
            setExamSubjectsInput(nextValue)
            setDraft({ ...draft, examSubjects: splitSubjectInput(nextValue) })
          }}
          placeholder={locale === 'en' ? 'e.g. English, Math, 408' : '例如：英语、数学、408'}
          className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none"
        />
        <input type="number" value={draft.dailyHours} onChange={(e) => setDraft({ ...draft, dailyHours: Number(e.target.value) || 1 })} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
      </div>
      <input type="date" value={draft.examDate} onChange={(e) => setDraft({ ...draft, examDate: e.target.value })} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
      <div className="space-y-1">
        <label className="text-xs font-medium text-muted-foreground">{t.studyPlan.motto}</label>
        <textarea
          value={draft.currentProgress}
          onChange={(e) => setDraft({ ...draft, currentProgress: e.target.value })}
          rows={3}
          placeholder={t.studyPlan.mottoPlaceholder}
          className="w-full rounded-xl bg-secondary px-3 py-2 text-sm outline-none resize-none"
        />
      </div>
      <div className="flex gap-2">
        <button type="button" onClick={() => onSave(draft)} className="rounded-lg bg-primary px-3 py-1.5 text-xs font-medium text-primary-foreground">{locale === 'en' ? 'Save' : '保存'}</button>
        <button type="button" onClick={onCancel} className="rounded-lg bg-secondary px-3 py-1.5 text-xs">{locale === 'en' ? 'Cancel' : '取消'}</button>
      </div>
    </div>
  )
}

function PhaseEditorCard({ locale, value, onCancel, onSave }: { locale: Locale; value: Phase; onCancel: () => void; onSave: (value: Phase) => void }) {
  const t = getCopy(locale)
  const [draft, setDraft] = useState(value)

  return (
    <div className="mb-4 rounded-2xl border border-border/50 bg-card p-4 shadow-elegant space-y-3">
      <input value={draft.name} onChange={(e) => setDraft({ ...draft, name: e.target.value })} placeholder={t.studyPlan.phaseName} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
      <div className="grid gap-3 md:grid-cols-2">
        <input type="date" value={draft.startDate} onChange={(e) => setDraft({ ...draft, startDate: e.target.value })} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
        <input type="date" value={draft.endDate} onChange={(e) => setDraft({ ...draft, endDate: e.target.value })} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
      </div>
      <textarea value={draft.goal} onChange={(e) => setDraft({ ...draft, goal: e.target.value })} rows={2} placeholder={t.studyPlan.phaseGoal} className="w-full rounded-xl bg-secondary px-3 py-2 text-sm outline-none resize-none" />
      <textarea value={draft.completionCriteria} onChange={(e) => setDraft({ ...draft, completionCriteria: e.target.value })} rows={2} placeholder={t.studyPlan.phaseCriteria} className="w-full rounded-xl bg-secondary px-3 py-2 text-sm outline-none resize-none" />
      <div className="grid gap-3 md:grid-cols-2">
        <label className="flex items-center gap-3 rounded-xl bg-secondary px-3 py-2 text-sm text-muted-foreground">
          <span>{t.studyPlan.progress}</span>
          <input type="range" min={0} max={100} value={draft.progress} onChange={(e) => setDraft({ ...draft, progress: parseInt(e.target.value, 10) })} className="flex-1" />
          <span className="text-foreground">{draft.progress}%</span>
        </label>
      </div>
      <div className="flex gap-2">
        <button type="button" onClick={() => onSave(draft)} className="rounded-lg bg-primary px-3 py-1.5 text-xs font-medium text-primary-foreground">{locale === 'en' ? 'Save stage' : '保存阶段'}</button>
        <button type="button" onClick={onCancel} className="rounded-lg bg-secondary px-3 py-1.5 text-xs">{locale === 'en' ? 'Cancel' : '取消'}</button>
      </div>
    </div>
  )
}

function WeekEditorCard({ locale, phases, value, onCancel, onSave }: { locale: Locale; phases: Phase[]; value: WeeklyPlan; onCancel: () => void; onSave: (value: WeeklyPlan) => void }) {
  const [draft, setDraft] = useState(value)
  const [focusSubjectsInput, setFocusSubjectsInput] = useState(value.focusSubjects.join(locale === 'en' ? ', ' : '、'))

  useEffect(() => {
    setDraft(value)
  }, [value])

  useEffect(() => {
    setFocusSubjectsInput(value.focusSubjects.join(locale === 'en' ? ', ' : '、'))
  }, [locale, value])

  return (
    <div className="mb-6 rounded-2xl border border-border/50 bg-card p-4 shadow-elegant space-y-3">
      <div className="grid gap-3 md:grid-cols-2">
        <input value={draft.weekLabel} onChange={(e) => setDraft({ ...draft, weekLabel: e.target.value })} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
        <select value={draft.phaseId ?? ''} onChange={(e) => setDraft({ ...draft, phaseId: e.target.value || undefined })} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none">
          <option value="">{locale === 'en' ? 'No fixed stage' : '暂不绑定阶段'}</option>
          {phases.map((phase) => <option key={phase.id} value={phase.id}>{phase.name}</option>)}
        </select>
      </div>
      <div className="grid gap-3 md:grid-cols-2">
        <input type="date" value={draft.startDate} onChange={(e) => setDraft({ ...draft, startDate: e.target.value })} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
        <input type="date" value={draft.endDate} onChange={(e) => setDraft({ ...draft, endDate: e.target.value })} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
      </div>
      <input value={draft.goal} onChange={(e) => setDraft({ ...draft, goal: e.target.value })} placeholder={locale === 'en' ? 'Week goal' : '周目标'} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
      <textarea value={draft.focus} onChange={(e) => setDraft({ ...draft, focus: e.target.value })} rows={2} placeholder={locale === 'en' ? 'Week focus' : '周重点'} className="w-full rounded-xl bg-secondary px-3 py-2 text-sm outline-none resize-none" />
      <textarea value={draft.summary} onChange={(e) => setDraft({ ...draft, summary: e.target.value })} rows={2} placeholder={locale === 'en' ? 'Week summary' : '周摘要'} className="w-full rounded-xl bg-secondary px-3 py-2 text-sm outline-none resize-none" />
      <input
        value={focusSubjectsInput}
        onChange={(e) => {
          const nextValue = e.target.value
          setFocusSubjectsInput(nextValue)
          setDraft({ ...draft, focusSubjects: splitSubjectInput(nextValue) })
        }}
        placeholder={locale === 'en' ? 'Focus subjects' : '重点科目'}
        className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none"
      />
      <input value={draft.subjectDistribution} onChange={(e) => setDraft({ ...draft, subjectDistribution: e.target.value })} placeholder={locale === 'en' ? 'Subject distribution' : '科目分配'} className="rounded-xl bg-secondary px-3 py-2 text-sm outline-none" />
      <div className="flex gap-2">
        <button type="button" onClick={() => onSave(draft)} className="rounded-lg bg-primary px-3 py-1.5 text-xs font-medium text-primary-foreground">{locale === 'en' ? 'Save week' : '保存周计划'}</button>
        <button type="button" onClick={onCancel} className="rounded-lg bg-secondary px-3 py-1.5 text-xs">{locale === 'en' ? 'Cancel' : '取消'}</button>
      </div>
    </div>
  )
}
