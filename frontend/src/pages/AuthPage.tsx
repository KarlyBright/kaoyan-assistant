import { useState } from 'react'
import type { AuthSession } from '../lib/types'
import { login, register } from '../lib/api'

interface AuthPageProps {
  onAuthenticated: (session: AuthSession) => void
}

export function AuthPage({ onAuthenticated }: AuthPageProps) {
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [nickname, setNickname] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const handleSubmit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setSubmitting(true)
    setError(null)

    try {
      const session = mode === 'login'
        ? await login({ username, password })
        : await register({ username, password, nickname: nickname || username })
      onAuthenticated(session)
    } catch (submitError) {
      setError(submitError instanceof Error ? submitError.message : '操作失败，请稍后再试')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="min-h-screen bg-background px-4 py-10">
      <div className="mx-auto flex min-h-[80vh] max-w-5xl items-center justify-center">
        <div className="grid w-full gap-8 rounded-[2rem] border border-border/60 bg-card p-6 shadow-elegant lg:grid-cols-[1.2fr_0.9fr] lg:p-10">
          <div className="flex flex-col justify-between rounded-[1.5rem] bg-gradient-to-br from-primary/10 via-background to-secondary/60 p-8">
            <div>
              <p className="text-sm font-medium uppercase tracking-[0.2em] text-primary/80">Kaoyan Mate</p>
              <h1 className="mt-4 text-4xl font-semibold tracking-tight text-foreground">登录后开始你的专属考研空间</h1>
              <p className="mt-4 max-w-xl text-sm leading-6 text-muted-foreground">
                登录注册后，聊天记录、学习规划、复盘和树洞数据都会按用户隔离保存，不再混在同一个演示账号里。
              </p>
            </div>
            <div className="mt-10 grid gap-3 text-sm text-muted-foreground">
              <div className="rounded-2xl border border-border/50 bg-background/70 p-4">择校推荐、学习规划、智能复盘统一绑定当前账号</div>
              <div className="rounded-2xl border border-border/50 bg-background/70 p-4">每个账号拥有独立的个人资料、打卡热力图和情绪记录</div>
            </div>
          </div>

          <div className="rounded-[1.5rem] border border-border/60 bg-background p-6">
            <div className="mb-6 flex rounded-full bg-secondary/70 p-1 text-sm">
              <button type="button" onClick={() => setMode('login')} className={`flex-1 rounded-full px-4 py-2 ${mode === 'login' ? 'bg-card text-foreground shadow-sm' : 'text-muted-foreground'}`}>登录</button>
              <button type="button" onClick={() => setMode('register')} className={`flex-1 rounded-full px-4 py-2 ${mode === 'register' ? 'bg-card text-foreground shadow-sm' : 'text-muted-foreground'}`}>注册</button>
            </div>

            <form className="space-y-4" onSubmit={handleSubmit}>
              <label className="block text-sm">
                <span className="mb-2 block text-muted-foreground">用户名</span>
                <input value={username} onChange={(e) => setUsername(e.target.value)} required className="w-full rounded-2xl border border-border/60 bg-card px-4 py-3 outline-none focus:border-primary" placeholder="请输入用户名" />
              </label>

              {mode === 'register' && (
                <label className="block text-sm">
                  <span className="mb-2 block text-muted-foreground">昵称</span>
                  <input value={nickname} onChange={(e) => setNickname(e.target.value)} required className="w-full rounded-2xl border border-border/60 bg-card px-4 py-3 outline-none focus:border-primary" placeholder="给自己取个昵称" />
                </label>
              )}

              <label className="block text-sm">
                <span className="mb-2 block text-muted-foreground">密码</span>
                <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} required className="w-full rounded-2xl border border-border/60 bg-card px-4 py-3 outline-none focus:border-primary" placeholder="至少 6 位密码" />
              </label>

              {error && <div className="rounded-2xl border border-red-500/30 bg-red-500/5 px-4 py-3 text-sm text-red-500">{error}</div>}

              <button type="submit" disabled={submitting} className="w-full rounded-2xl bg-primary px-4 py-3 text-sm font-medium text-primary-foreground transition-opacity hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-60">
                {submitting ? '提交中...' : mode === 'login' ? '登录进入' : '注册并进入'}
              </button>
            </form>
          </div>
        </div>
      </div>
    </div>
  )
}
