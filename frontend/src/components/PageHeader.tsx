import { Link, useLocation } from 'react-router-dom'
import { ArrowLeft, Globe, LogOut } from 'lucide-react'
import { type Locale } from '../lib/copy'
import { getCopy } from '../lib/copy'

interface PageHeaderProps {
  locale: Locale
  onLocaleChange: (locale: Locale) => void
  onLogout: () => void
}

export function PageHeader({ locale, onLocaleChange, onLogout }: PageHeaderProps) {
  const t = getCopy(locale)
  const location = useLocation()

  const handleLocaleChange = () => {
    onLocaleChange(locale === 'en' ? 'zh' : 'en')
  }

  const titles: Record<string, string> = {
    '/chat': t.nav.chat,
    '/study-plan': t.nav.studyPlan,
    '/mood': t.nav.mood,
  }

  return (
    <header className="sticky top-0 z-50 bg-background/80 backdrop-blur-md border-b border-border/50">
      <div className="max-w-7xl mx-auto px-4 h-16 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <Link
            to="/"
            className="flex items-center gap-2 text-sm text-muted-foreground hover:text-foreground transition-colors"
          >
            <ArrowLeft className="size-4" />
            <span>{t.nav.backHome}</span>
          </Link>
          {location.pathname !== '/' && (
            <span className="text-sm font-medium tracking-tight">
              {titles[location.pathname] ?? ''}
            </span>
          )}
        </div>
        <div className="flex items-center gap-2">
          <button
            onClick={handleLocaleChange}
            className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium tracking-wider uppercase rounded-full border border-border/60 bg-secondary/40 hover:bg-secondary transition-colors cursor-pointer"
            aria-label={locale === 'en' ? 'Switch to Chinese' : '切换到英文'}
          >
            <Globe className="size-3" />
            {locale === 'en' ? '中文' : 'EN'}
          </button>
          <button
            onClick={onLogout}
            className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-full border border-border/60 bg-secondary/40 hover:bg-secondary transition-colors cursor-pointer"
          >
            <LogOut className="size-3" />
            {locale === 'en' ? 'Logout' : '退出'}
          </button>
        </div>
      </div>
    </header>
  )
}
