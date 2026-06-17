import type { AuthSession } from './types'
import { readStorage, writeStorage } from './storage'

export const AUTH_SESSION_KEY = 'kaoyan-auth-session'

export function readAuthSession(): AuthSession | null {
  return readStorage<AuthSession | null>(AUTH_SESSION_KEY, null)
}

export function writeAuthSession(session: AuthSession): void {
  writeStorage(AUTH_SESSION_KEY, session)
}

export function patchAuthSessionUser(updater: (session: AuthSession) => AuthSession): void {
  const session = readAuthSession()
  if (!session) {
    return
  }
  writeAuthSession(updater(session))
}

export function clearAuthSession(): void {
  localStorage.removeItem(AUTH_SESSION_KEY)
}

export function getScopedStorageKey(baseKey: string): string {
  const session = readAuthSession()
  return session ? `${baseKey}:${session.user.id}` : baseKey
}
