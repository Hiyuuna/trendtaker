import type { PickItem } from './api'

const FULL_NAME = /^[A-Za-z0-9-]+\/[A-Za-z0-9._-]+$/
const SEEN_KEY = 'trendtaker.seenPicks'
const OPENED_KEY = 'trendtaker.pickOpened'

export const pickNumber = new Intl.NumberFormat('ko-KR')

export function repoUrl(fullName: string) {
  return FULL_NAME.test(fullName) ? `https://github.com/${fullName}` : null
}

export function ageDays(pick: PickItem) {
  const days = Math.floor((Date.parse(pick.pickedOn) - Date.parse(pick.createdAt)) / 86_400_000)
  return Number.isFinite(days) && days >= 0 ? days : null
}

export function signed(value: number) {
  return value > 0 ? `+${pickNumber.format(value)}` : pickNumber.format(value)
}

function read(key: string): string | null {
  try {
    return localStorage.getItem(key)
  } catch {
    return null
  }
}

function write(key: string, value: string) {
  try {
    localStorage.setItem(key, value)
  } catch {
    // 저장이 막힌 브라우저에서는 이번 방문 동안만 기억한다
  }
}

export function loadSeen(): string[] {
  try {
    const parsed: unknown = JSON.parse(read(SEEN_KEY) ?? '[]')
    return Array.isArray(parsed) ? parsed.filter((v): v is string => typeof v === 'string') : []
  } catch {
    return []
  }
}

export function saveSeen(seen: string[]) {
  write(SEEN_KEY, JSON.stringify(seen))
}

/** 오늘 고른 리포를 이미 열어 봤는지. 새 리포가 뽑히면 다시 false가 된다. */
export function openedPick(): string | null {
  return read(OPENED_KEY)
}

export function markPickOpened(pickedOn: string) {
  write(OPENED_KEY, pickedOn)
}
