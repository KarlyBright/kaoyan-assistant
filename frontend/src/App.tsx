import { useState, useEffect, useCallback } from 'react'
import { Routes, Route } from 'react-router-dom'
import { type Locale } from './lib/copy'
import { readStorage, writeStorage } from './lib/storage'
import { clearAuthSession, readAuthSession, writeAuthSession } from './lib/auth'
import { getCurrentUser, logout } from './lib/api'
import type { AuthSession } from './lib/types'
import { DashboardPage } from './pages/DashboardPage'
import { ChatPage } from './pages/ChatPage'
import { StudyPlanPage } from './pages/StudyPlanPage'
import { MoodPage } from './pages/MoodPage'
import { AuthPage } from './pages/AuthPage'

const LOCALE_STORAGE_KEY = 'kaoyan-locale'

export function App() {
  const [locale, setLocale] = useState<Locale>(() =>
    readStorage<Locale>(LOCALE_STORAGE_KEY, 'zh'),
  )
  const [authSession, setAuthSession] = useState<AuthSession | null>(() => readAuthSession())
  const [checkingSession, setCheckingSession] = useState(() => readAuthSession() !== null)

  useEffect(() => {
    document.documentElement.lang = locale === 'zh' ? 'zh-CN' : 'en'
    writeStorage(LOCALE_STORAGE_KEY, locale)
  }, [locale])

  const toggleLocale = useCallback(() => {
    setLocale((prev) => (prev === 'en' ? 'zh' : 'en'))
  }, [])

  useEffect(() => {
    const bootstrap = async () => {
      const session = readAuthSession()
      if (!session) {
        setCheckingSession(false)
        return
      }

      try {
        const user = await getCurrentUser()
        const nextSession = { ...session, user }
        writeAuthSession(nextSession)
        setAuthSession(nextSession)
      } catch {
        clearAuthSession()
        setAuthSession(null)
      } finally {
        setCheckingSession(false)
      }
    }

    void bootstrap()
  }, [])

  const handleAuthenticated = useCallback((session: AuthSession) => {
    writeAuthSession(session)
    setAuthSession(session)
  }, [])

  const handleLogout = useCallback(async () => {
    try {
      await logout()
    } catch {
      // ignore and clear local session anyway
    }
    clearAuthSession()
    setAuthSession(null)
  }, [])

  if (checkingSession) {
    return <main className="min-h-screen bg-background" />
  }

  if (!authSession) {
    return <AuthPage onAuthenticated={handleAuthenticated} />
  }

  return (
    <main className="min-h-screen selection:bg-primary selection:text-primary-foreground">
      <Routes>
        <Route
          path="/"
          element={<DashboardPage locale={locale} onLocaleChange={toggleLocale} onLogout={handleLogout} />}
        />
        <Route
          path="/chat"
          element={<ChatPage locale={locale} onLocaleChange={toggleLocale} onLogout={handleLogout} />}
        />
        <Route
          path="/study-plan"
          element={<StudyPlanPage locale={locale} onLocaleChange={toggleLocale} onLogout={handleLogout} />}
        />
        <Route
          path="/mood"
          element={<MoodPage locale={locale} onLocaleChange={toggleLocale} onLogout={handleLogout} />}
        />
      </Routes>
    </main>
  )
}
