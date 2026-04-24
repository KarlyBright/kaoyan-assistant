import { readStorage, writeStorage } from './storage'
import type { CheckInRecord } from './types'
import { getScopedStorageKey } from './auth'

export const CHECKIN_KEY = 'kaoyan-checkin'
export const CHECKIN_UPDATED_EVENT = 'kaoyan:checkin-updated'

function getToday(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

export function readCheckIns(): CheckInRecord[] {
  return readStorage<CheckInRecord[]>(getScopedStorageKey(CHECKIN_KEY), [])
}

export function upsertCheckIn(date: string, checked = true): CheckInRecord[] {
  const existing = readCheckIns()
  const next = existing.some((record) => record.date === date)
    ? existing.map((record) => (record.date === date ? { ...record, checked } : record))
    : [...existing, { date, checked }]

  writeStorage(getScopedStorageKey(CHECKIN_KEY), next)
  window.dispatchEvent(new CustomEvent(CHECKIN_UPDATED_EVENT))
  return next
}

export function markTodayCheckIn(): CheckInRecord[] {
  return upsertCheckIn(getToday(), true)
}
