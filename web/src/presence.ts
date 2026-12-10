import { useSyncExternalStore } from 'react'

// 탭마다 무작위 번호를 하나 만들어 1분마다 "보고 있어요" 신호를 보낸다. 번호는 이 탭에만 있고(sessionStorage)
// 쿠키나 로그인 정보와 묶지 않는다. 서버는 지금 보고 있는 탭 수가 적으면 숫자를 주지 않는다.
const INTERVAL_MS = 60_000

let online: { count: number; members: number | null } | null = null
const listeners = new Set<() => void>()

function tabId() {
  try {
    const saved = sessionStorage.getItem('trendtaker.tab')
    if (saved) return saved
    const bytes = new Uint8Array(16)
    crypto.getRandomValues(bytes)
    const id = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
    sessionStorage.setItem('trendtaker.tab', id)
    return id
  } catch {
    return null
  }
}

async function beat(id: string) {
  // 다른 탭을 보고 있을 때는 세지 않는다.
  if (document.visibilityState !== 'visible') return
  try {
    const response = await fetch('/presence', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ id }),
      cache: 'no-store',
      credentials: 'same-origin',
    })
    if (!response.ok) return
    const body = (await response.json()) as { online: number | null; shown: boolean; members?: number | null }
    online = body.shown && body.online != null ? { count: body.online, members: body.members ?? null } : null
    listeners.forEach((l) => l())
  } catch {
    // 신호를 못 보내도 화면에는 아무 영향이 없다.
  }
}

function start() {
  const id = tabId()
  if (!id) return
  void beat(id)
  setInterval(() => void beat(id), INTERVAL_MS)
  document.addEventListener('visibilitychange', () => void beat(id))
}

start()

export function useOnline() {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener)
      return () => listeners.delete(listener)
    },
    () => online,
  )
}
