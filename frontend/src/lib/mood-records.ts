import { generateId, readStorage, writeStorage } from './storage'
import type { MoodRecord, MoodType } from './types'
import { getScopedStorageKey } from './auth'

const MOOD_RECORDS_KEY = 'kaoyan-mood-records'
export const MOOD_RECORDS_UPDATED_EVENT = 'kaoyan:mood-records-updated'

function timestampToDateKey(timestamp: number): string {
  const d = new Date(timestamp)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

export function readMoodRecords(): MoodRecord[] {
  return readStorage<MoodRecord[]>(getScopedStorageKey(MOOD_RECORDS_KEY), [])
    .filter((record) => typeof record?.id === 'string' && typeof record?.content === 'string' && typeof record?.timestamp === 'number')
    .sort((a, b) => a.timestamp - b.timestamp)
}

export function createMoodRecord(payload: {
  content: string
  moodType: MoodType
  relatedStudyData?: MoodRecord['relatedStudyData']
}): MoodRecord {
  return {
    id: generateId(),
    content: payload.content,
    moodType: payload.moodType,
    timestamp: Date.now(),
    tags: [],
    relatedStudyData: payload.relatedStudyData,
  }
}

export function saveMoodRecord(record: MoodRecord): MoodRecord[] {
  const next = [...readMoodRecords(), record].sort((a, b) => a.timestamp - b.timestamp)
  writeStorage(getScopedStorageKey(MOOD_RECORDS_KEY), next)
  window.dispatchEvent(new CustomEvent(MOOD_RECORDS_UPDATED_EVENT))
  return next
}

export function buildMoodRecordMap(records: MoodRecord[]): Map<string, MoodRecord> {
  const map = new Map<string, MoodRecord>()

  for (const record of records) {
    map.set(timestampToDateKey(record.timestamp), record)
  }

  return map
}
