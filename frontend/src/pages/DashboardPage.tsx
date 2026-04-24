import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { motion } from 'framer-motion'
import { gsap } from 'gsap'
import { MessageSquare, BookOpen, Heart, Globe } from 'lucide-react'
import { type Locale } from '../lib/copy'
import { getCopy } from '../lib/copy'
import { CHECKIN_UPDATED_EVENT, readCheckIns } from '../lib/checkins'
import { getScopedStorageKey, readAuthSession } from '../lib/auth'
import { readStorage } from '../lib/storage'
import type { CheckInRecord, UserProfile } from '../lib/types'

const USER_PROFILE_KEY = 'kaoyan-user-profile'

const defaultUserProfile: UserProfile = {
  avatar: 'https://api.dicebear.com/7.x/avataaars/svg?seed=KaoyanStudent',
  nickname: '考研学子',
  signature: '坚持就是胜利！',
  status: 'online',
  targetSchool: '',
  targetMajor: '',
}

function getLocalizedFallbackProfile(locale: Locale): UserProfile {
  return {
    ...defaultUserProfile,
    nickname: locale === 'en' ? 'Kaoyan Student' : '考研学子',
    signature: locale === 'en' ? 'Keep going, you got this!' : '坚持就是胜利！',
  }
}

function loadUserProfile(locale: Locale): UserProfile {
  const storedProfile = readStorage<Partial<UserProfile>>(getScopedStorageKey(USER_PROFILE_KEY), {})
  const authUser = readAuthSession()?.user

  return {
    ...getLocalizedFallbackProfile(locale),
    ...(authUser ? {
      nickname: authUser.nickname,
      avatar: authUser.avatar,
      signature: authUser.signature,
      status: authUser.status,
      targetSchool: authUser.targetSchool,
      targetMajor: authUser.targetMajor,
      examSubjects: authUser.examSubjects,
    } : {}),
    ...storedProfile,
  }
}

function getToday(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function getMonthLabel(locale: Locale): string {
  const formatter = new Intl.DateTimeFormat(locale === 'en' ? 'en-US' : 'zh-CN', {
    year: 'numeric',
    month: 'long',
  })

  return formatter.format(new Date())
}

function getCurrentMonthDates(): Array<string | null> {
  const today = new Date()
  const year = today.getFullYear()
  const month = today.getMonth()
  const firstDay = new Date(year, month, 1)
  const daysInMonth = new Date(year, month + 1, 0).getDate()
  const leadingEmptyDays = firstDay.getDay()
  const dates: Array<string | null> = []

  for (let i = 0; i < leadingEmptyDays; i++) {
    dates.push(null)
  }

  for (let day = 1; day <= daysInMonth; day++) {
    dates.push(`${year}-${String(month + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`)
  }

  return dates
}

function calcStreak(records: CheckInRecord[]): number {
  let streak = 0
  const today = new Date()
  for (let i = 0; i < 365; i++) {
    const d = new Date(today)
    d.setDate(d.getDate() - i)
    const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
    const rec = records.find((r) => r.date === key)
    if (rec?.checked) {
      streak++
    } else if (i > 0) {
      break
    }
  }
  return streak
}

interface DashboardPageProps {
  locale: Locale
  onLocaleChange: (locale: Locale) => void
  onLogout: () => void
}

const featureCards = [
  { icon: MessageSquare, key: 'chat', route: '/chat' },
  { icon: BookOpen, key: 'studyPlan', route: '/study-plan' },
  { icon: Heart, key: 'mood', route: '/mood' },
] as const

export function DashboardPage({ locale, onLocaleChange, onLogout }: DashboardPageProps) {
  const t = getCopy(locale)
  const navigate = useNavigate()
  const containerRef = useRef<HTMLDivElement>(null)

  const [userProfile, setUserProfile] = useState<UserProfile>(() => loadUserProfile(locale))
  const [heatmapRecords, setHeatmapRecords] = useState<CheckInRecord[]>(() => readCheckIns())

  const dates = getCurrentMonthDates()
  const today = getToday()
  const streak = calcStreak(heatmapRecords)
  const monthLabel = getMonthLabel(locale)
  const weekdayLabels = locale === 'en'
    ? ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat']
    : ['日', '一', '二', '三', '四', '五', '六']

  useEffect(() => {
    const ctx = gsap.context(() => {
      const items = gsap.utils.toArray('.bento-item')
      items.forEach((item, i) => {
        gsap.fromTo(
          item as gsap.TweenTarget,
          { opacity: 0, y: 40, scale: 0.95 },
          {
            opacity: 1,
            y: 0,
            scale: 1,
            duration: 0.8,
            ease: 'power3.out',
            delay: i * 0.1,
          },
        )
      })
    }, containerRef)
    return () => ctx.revert()
  }, [])

  useEffect(() => {
    setUserProfile(loadUserProfile(locale))
    setHeatmapRecords(readCheckIns())

    const reloadUserProfile = () => {
      setUserProfile(loadUserProfile(locale))
    }

    const reloadHeatmap = () => {
      setHeatmapRecords(readCheckIns())
    }

    const handleVisibilityChange = () => {
      if (document.visibilityState === 'visible') {
        reloadUserProfile()
      }
    }

    window.addEventListener('focus', reloadUserProfile)
    window.addEventListener('pageshow', reloadUserProfile)
    window.addEventListener('storage', reloadUserProfile)
    window.addEventListener('focus', reloadHeatmap)
    window.addEventListener('pageshow', reloadHeatmap)
    window.addEventListener('storage', reloadHeatmap)
    window.addEventListener(CHECKIN_UPDATED_EVENT, reloadHeatmap)
    document.addEventListener('visibilitychange', handleVisibilityChange)

    return () => {
      window.removeEventListener('focus', reloadUserProfile)
      window.removeEventListener('pageshow', reloadUserProfile)
      window.removeEventListener('storage', reloadUserProfile)
      window.removeEventListener('focus', reloadHeatmap)
      window.removeEventListener('pageshow', reloadHeatmap)
      window.removeEventListener('storage', reloadHeatmap)
      window.removeEventListener(CHECKIN_UPDATED_EVENT, reloadHeatmap)
      document.removeEventListener('visibilitychange', handleVisibilityChange)
    }
  }, [locale])

  const featureTitles: Record<string, string> = {
    chat: t.nav.chat,
    studyPlan: t.nav.studyPlan,
    mood: t.nav.mood,
  }

  const featureDescs: Record<string, string> = {
    chat: locale === 'en' ? 'Chat with AI assistant' : '和 AI 助手对话',
    studyPlan: locale === 'en' ? 'Manage your study plans' : '管理你的学习计划',
    mood: locale === 'en' ? 'Record your mood' : '记录你的心情',
  }

  return (
    <div
      ref={containerRef}
      className="max-w-7xl mx-auto px-4 min-h-screen flex flex-col justify-center py-8 lg:py-12"
    >
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4 auto-rows-min md:auto-rows-[220px]">
        {/* Profile Card - spans 2 cols, 2 rows */}
        <div className="bento-item lg:col-span-2 lg:row-span-2">
          <div className="flex flex-col justify-between h-full p-8 bg-card rounded-[2.5rem] border border-border/50 shadow-elegant overflow-hidden relative group">
            <div className="absolute inset-0 bg-gradient-to-br from-primary/5 to-transparent opacity-0 group-hover:opacity-100 transition-opacity duration-500" />
            <div className="relative z-10">
              <motion.div
                initial={{ opacity: 0, y: 20 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.5 }}
                className="flex items-start justify-between gap-4 mb-6"
              >
                <div className="flex items-center gap-2 min-w-0">
                  <div className="w-3 h-3 rounded-full bg-emerald-500 animate-pulse shrink-0" />
                  <span className="text-sm font-medium tracking-wider uppercase opacity-60">
                    {t.dashboard.online}
                  </span>
                </div>
                <button
                  onClick={() => onLocaleChange(locale === 'en' ? 'zh' : 'en')}
                  className="flex shrink-0 items-center gap-1.5 px-3 py-1.5 text-xs font-medium tracking-wider uppercase rounded-full border border-border/60 bg-secondary/40 hover:bg-secondary transition-colors cursor-pointer"
                  aria-label={locale === 'en' ? 'Switch to Chinese' : '切换到英文'}
                >
                  <Globe className="size-3" />
                  {locale === 'en' ? '中文' : 'EN'}
                </button>
                <button
                  onClick={onLogout}
                  className="flex shrink-0 items-center gap-1.5 px-3 py-1.5 text-xs font-medium tracking-wider uppercase rounded-full border border-border/60 bg-secondary/40 hover:bg-secondary transition-colors cursor-pointer"
                >
                  {locale === 'en' ? 'Logout' : '退出'}
                </button>
              </motion.div>
              <motion.h1
                initial={{ opacity: 0, y: 20 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.5, delay: 0.1 }}
                className="text-4xl md:text-5xl font-semibold leading-[1.1] tracking-tight"
              >
                {t.dashboard.title}{' '}
                <br />
                <span className="opacity-40">{t.dashboard.subtitle}</span>
              </motion.h1>
            </div>
            <div className="relative z-10 mt-auto pt-8 flex items-center gap-4">
              <div className="w-14 h-14 rounded-full border border-border overflow-hidden bg-secondary">
                <img
                  src={userProfile.avatar}
                  alt="Avatar"
                  className="w-full h-full object-cover"
                />
              </div>
              <div className="min-w-0 flex-1">
                <p className="text-sm font-medium">
                  {userProfile.nickname}
                </p>
                <p className="text-xs opacity-50">
                  {userProfile.signature}
                </p>
                <div className="mt-3 flex flex-wrap gap-2 text-[11px]">
                  <span className="rounded-full bg-secondary px-3 py-1 text-foreground/80">
                    {locale === 'en' ? 'Target School' : '目标院校'}
                    <span className="ml-1 font-medium text-foreground">
                      {userProfile.targetSchool ||
                        (locale === 'en' ? 'To be confirmed' : '待确认')}
                    </span>
                  </span>
                  <span className="rounded-full bg-secondary px-3 py-1 text-foreground/80">
                    {locale === 'en' ? 'Target Major' : '目标专业'}
                    <span className="ml-1 font-medium text-foreground">
                      {userProfile.targetMajor ||
                        (locale === 'en' ? 'To be confirmed' : '待确认')}
                    </span>
                  </span>
                </div>
              </div>
            </div>
          </div>
        </div>

        {/* Check-in Heatmap Card */}
        <div className="bento-item lg:row-span-2">
          <div className="flex h-full flex-col overflow-hidden p-5 bg-card rounded-[2.5rem] border border-border/50 shadow-elegant">
            <div className="mb-3 space-y-2.5">
              <div className="flex items-center justify-between gap-3">
                <h3 className="text-sm font-semibold tracking-tight">
                  {t.dashboard.streakLabel}
                </h3>
                <span className="text-2xl font-bold text-primary">
                  {streak}
                  <span className="text-xs font-normal opacity-60 ml-1">
                    {t.dashboard.days}
                  </span>
                </span>
              </div>
              <div className="flex items-center justify-between rounded-2xl border border-border/50 bg-secondary/30 px-3 py-1.5">
                <span className="text-[11px] font-medium uppercase tracking-[0.18em] text-muted-foreground">
                  {locale === 'en' ? 'Month' : '月份'}
                </span>
                <span className="text-xs font-semibold text-foreground md:text-sm">
                  {monthLabel}
                </span>
              </div>
            </div>

            <div className="mb-1 grid grid-cols-7 gap-1">
              {weekdayLabels.map((label) => (
                <div
                  key={label}
                  className="flex h-5 items-center justify-center text-[9px] font-medium uppercase tracking-wide text-muted-foreground/80"
                >
                  {label}
                </div>
              ))}
            </div>

            <div className="grid grid-cols-7 gap-1 content-start">
              {dates.map((date, index) => {
                if (!date) {
                  return <div key={`empty-${index}`} className="aspect-square" aria-hidden="true" />
                }

                const rec = heatmapRecords.find((r) => r.date === date)
                const isToday = date === today
                const isPast = date < today
                const isChecked = rec?.checked ?? false
                const dayNum = date.split('-')[2]

                let bgColor = 'bg-secondary/40'
                if (isChecked) {
                  bgColor = isToday ? 'bg-primary' : 'bg-primary/70'
                }

                return (
                  <div
                    key={date}
                    title={date}
                    className={`aspect-square rounded-[10px] transition-all duration-200 ${bgColor} flex items-center justify-center text-[9px] font-medium md:text-[10px] ${
                      isToday
                        ? 'ring-2 ring-primary/30'
                        : ''
                    } ${isPast && !isChecked ? 'opacity-40' : ''} ${
                      isChecked
                        ? 'text-primary-foreground'
                        : 'text-muted-foreground'
                    }`}
                  >
                    {dayNum}
                  </div>
                )
              })}
            </div>
          </div>
        </div>

        {/* Feature Jump Cards */}
        {featureCards.map(({ icon: Icon, key, route }) => (
          <motion.div
            key={key}
            whileHover={{ scale: 1.05 }}
            transition={{ duration: 0.4, ease: 'easeOut' }}
            whileTap={{ scale: 0.98 }}
            onClick={() => navigate(route)}
            className="bento-item cursor-pointer"
          >
            <div className="flex flex-col justify-between h-full p-8 bg-card rounded-[2.5rem] border border-border/50 shadow-elegant overflow-hidden relative group">
              <div className="absolute inset-0 bg-gradient-to-br from-primary/5 to-transparent opacity-0 group-hover:opacity-100 transition-opacity duration-500" />
              <div className="relative z-10">
                <div className="w-12 h-12 rounded-2xl bg-primary/10 flex items-center justify-center mb-4">
                  <Icon className="size-6 text-primary" />
                </div>
                <h3 className="text-xl font-semibold tracking-tight mb-1">
                  {featureTitles[key]}
                </h3>
                <p className="text-sm opacity-50">{featureDescs[key]}</p>
              </div>
              <div className="relative z-10 mt-auto pt-4">
                <span className="text-xs font-medium tracking-wider uppercase opacity-40 group-hover:opacity-70 transition-opacity">
                  →
                </span>
              </div>
            </div>
          </motion.div>
        ))}
      </div>
    </div>
  )
}
