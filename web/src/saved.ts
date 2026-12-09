import { useSyncExternalStore } from 'react'

// 담아 둔 리포는 이 브라우저에만 저장한다. 서버에는 소식을 볼 때만 목록을 잠깐 보낸다.
const STORAGE_KEY = 'trendtaker.saved'
export const MAX_SAVED = 200
const NAME = /^[A-Za-z0-9_.-]{1,39}\/[A-Za-z0-9_.-]{1,100}$/

let saved: string[] = load()
const listeners = new Set<() => void>()

function load(): string[] {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    const parsed: unknown = raw ? JSON.parse(raw) : []
    return Array.isArray(parsed) ? parsed.filter((v): v is string => typeof v === 'string' && NAME.test(v)).slice(0, MAX_SAVED) : []
  } catch {
    return []
  }
}

function set(next: string[]) {
  saved = next
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(next))
  } catch {
    // 저장하지 못해도 이번 화면에는 적용됨
  }
  listeners.forEach((l) => l())
}

function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

const same = (a: string, b: string) => a.toLowerCase() === b.toLowerCase()

export function isSaved(fullName: string) {
  return saved.some((s) => same(s, fullName))
}

// 새로 담은 리포가 위에 오게 앞에 넣는다.
export function toggleSaved(fullName: string) {
  if (isSaved(fullName)) {
    set(saved.filter((s) => !same(s, fullName)))
    if (notes[fullName.toLowerCase()]) setNote(fullName, '')
  } else if (saved.length < MAX_SAVED && NAME.test(fullName)) set([fullName, ...saved])
}

export function removeSaved(fullName: string) {
  set(saved.filter((s) => !same(s, fullName)))
}

export function clearSaved() {
  set([])
}

// 계정에서 받아 온 목록으로 이 브라우저의 목록을 바꿀 때 쓴다.
export function replaceSaved(next: string[]) {
  set(next.filter((s) => NAME.test(s)).slice(0, MAX_SAVED))
}

export function getSaved() {
  return saved
}

export function subscribeSaved(listener: () => void) {
  return subscribe(listener)
}

// 담은 리포마다 나만 보는 메모. 이 브라우저에만 저장하고, 로그인하면 계정에도 저장한다(account.ts).
const NOTES_KEY = 'trendtaker.notes'
export const MAX_NOTE = 500
let notes: Record<string, string> = loadNotes()
const noteListeners = new Set<() => void>()

function loadNotes(): Record<string, string> {
  try {
    const parsed: unknown = JSON.parse(localStorage.getItem(NOTES_KEY) ?? '{}')
    if (!parsed || typeof parsed !== 'object') return {}
    return Object.fromEntries(
      Object.entries(parsed as Record<string, unknown>).filter(
        (e): e is [string, string] => typeof e[1] === 'string' && NAME.test(e[0]),
      ),
    )
  } catch {
    return {}
  }
}

function setNotes(next: Record<string, string>) {
  notes = next
  try {
    localStorage.setItem(NOTES_KEY, JSON.stringify(next))
  } catch {
    // 저장하지 못해도 이번 화면에는 적용됨
  }
  noteListeners.forEach((l) => l())
}

const key = (fullName: string) => fullName.toLowerCase()

export function noteOf(fullName: string) {
  return notes[key(fullName)] ?? ''
}

export function setNote(fullName: string, text: string) {
  const trimmed = text.trim().slice(0, MAX_NOTE)
  const next = { ...notes }
  if (trimmed) next[key(fullName)] = trimmed
  else delete next[key(fullName)]
  setNotes(next)
}

export function getNotes() {
  return notes
}

// 계정에서 받아 온 메모로 바꿀 때 쓴다.
export function replaceNotes(next: Record<string, string>) {
  setNotes(Object.fromEntries(Object.entries(next).map(([k, v]) => [key(k), v])))
}

export function subscribeNotes(listener: () => void) {
  noteListeners.add(listener)
  return () => noteListeners.delete(listener)
}

export function useNotes() {
  return useSyncExternalStore(
    (listener) => {
      noteListeners.add(listener)
      return () => noteListeners.delete(listener)
    },
    () => notes,
  )
}

export function useSaved() {
  return useSyncExternalStore(subscribe, () => saved)
}

// 다른 기기로 옮길 때 쓰는 링크. 서버에 저장하지 않고 주소에 목록을 담는다.
export function exportLink() {
  return `${location.origin}/?saved=${saved.map(encodeURIComponent).join(',')}`
}

// 주소에 ?saved=가 있으면 지금 목록에 합치고, 주소에서는 지운다(새로고침이나 공유 때 다시 붙지 않게).
export function importFromUrl(): number {
  const params = new URLSearchParams(location.search)
  const raw = params.get('saved')
  if (raw == null) return 0
  const incoming = raw.split(',').map((s) => decodeURIComponent(s.trim())).filter((s) => NAME.test(s))
  const added = incoming.filter((s) => !isSaved(s))
  if (added.length > 0) set([...saved, ...added].slice(0, MAX_SAVED))
  params.delete('saved')
  const rest = params.toString()
  history.replaceState(null, '', location.pathname + (rest ? `?${rest}` : '') + location.hash)
  return added.length
}

// 페이지를 처음 불러올 때 한 번만 링크의 목록을 합친다. 합친 개수를 화면 안내에 쓴다.
export const importedOnLoad = importFromUrl()
