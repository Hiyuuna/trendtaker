import { useSyncExternalStore } from 'react'
import { getNotes, getSaved, replaceNotes, replaceSaved, subscribeNotes, subscribeSaved } from './saved'

// 로그인은 담은 리포를 여러 기기에서 이어 보려고만 쓴다. 로그인하지 않아도 모든 기능을 쓸 수 있다.
// 서버에서 로그인을 끄면(/auth/me가 404) 계정 화면을 아예 보여 주지 않는다.
export type AccountState =
  | { status: 'loading' }
  | { status: 'unavailable' }
  | { status: 'loggedOut'; passwordMinLength: number }
  | { status: 'loggedIn'; username: string; passwordMinLength: number }

type AuthStateResponse = { username: string | null; passwordMinLength: number }
type AuthErrorResponse = { error: string; detail?: string | null }

export class AuthError extends Error {
  code: string
  detail: string | null
  constructor(code: string, detail: string | null = null) {
    super(code)
    this.code = code
    this.detail = detail
  }
}

let state: AccountState = { status: 'loading' }
const listeners = new Set<() => void>()
let syncing = false
let pushTimer: ReturnType<typeof setTimeout> | undefined

function setState(next: AccountState) {
  state = next
  listeners.forEach((l) => l())
}

function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export function useAccount() {
  return useSyncExternalStore(subscribe, () => state)
}

async function send(method: string, path: string, body?: unknown) {
  return fetch(path, {
    method,
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
    cache: 'no-store',
    credentials: 'same-origin',
  })
}

async function failure(response: Response): Promise<never> {
  let parsed: AuthErrorResponse | null = null
  try {
    parsed = (await response.json()) as AuthErrorResponse
  } catch {
    // 본문이 없거나 JSON이 아님
  }
  throw new AuthError(parsed?.error ?? String(response.status), parsed?.detail ?? null)
}

export async function loadAccount() {
  try {
    const response = await send('GET', '/auth/me')
    if (response.status === 404) return setState({ status: 'unavailable' })
    if (!response.ok) return setState({ status: 'unavailable' })
    const me = (await response.json()) as AuthStateResponse
    if (me.username) {
      setState({ status: 'loggedIn', username: me.username, passwordMinLength: me.passwordMinLength })
      await pullSaved()
    } else {
      setState({ status: 'loggedOut', passwordMinLength: me.passwordMinLength })
    }
  } catch {
    setState({ status: 'unavailable' })
  }
}

type ServerSaved = { repos: string[]; notes: Record<string, string> }

async function fetchServerSaved(): Promise<ServerSaved> {
  const response = await send('GET', '/me/saved')
  if (!response.ok) return failure(response)
  return (await response.json()) as ServerSaved
}

async function pushSaved(repos: string[]) {
  const response = await send('PUT', '/me/saved', { repos })
  if (!response.ok) return failure(response)
  return (await response.json()) as ServerSaved
}

// 리포 하나만 담거나 뺀다. 목록 전체를 보내면 다른 기기에서 담은 리포를 이 기기의 옛 목록이 지워 버린다.
async function pushSavedOne(action: 'add' | 'remove', fullName: string) {
  const response = await send('POST', `/me/saved/${action}`, { fullName })
  if (!response.ok) return failure(response)
}

async function pushNote(fullName: string, note: string) {
  const response = await send('PUT', '/me/notes', { fullName, note })
  if (!response.ok) return failure(response)
}

// 계정에 마지막으로 맞춘 메모. 바뀐 메모만 서버로 보내려고 기억해 둔다.
let syncedNotes: Record<string, string> = {}

// 계정에 마지막으로 맞춘 담은 목록. 이것과 달라진 리포만 서버로 보낸다.
let syncedSaved: string[] = []

function applyServer(server: ServerSaved) {
  syncing = true
  replaceSaved(server.repos)
  replaceNotes(server.notes)
  syncedNotes = { ...getNotes() }
  syncedSaved = [...getSaved()]
  syncing = false
}

// 다른 기기에서 바꾼 목록을 받아 온다. 받아 오는 동안 생긴 변경을 다시 서버로 보내지 않게 막는다.
async function pullSaved() {
  applyServer(await fetchServerSaved())
}

const same = (a: string, b: string) => a.toLowerCase() === b.toLowerCase()

// 처음 로그인할 때 이 브라우저에 담아 둔 목록을 계정 목록과 합칠지 묻는다. 합치면 중복을 뺀 합집합이 된다.
// 메모는 계정 쪽을 남기고, 계정에 메모가 없는 리포만 이 브라우저의 메모를 올린다.
async function mergeAfterLogin(confirmMerge: (count: number) => boolean) {
  const server = await fetchServerSaved()
  const localNotes = { ...getNotes() }
  const onlyLocal = getSaved().filter((name) => !server.repos.some((s) => same(s, name)))
  let result = server
  if (onlyLocal.length > 0 && confirmMerge(onlyLocal.length)) {
    result = await pushSaved([...onlyLocal, ...server.repos])
    const hasServerNote = new Set(Object.keys(result.notes).map((k) => k.toLowerCase()))
    for (const name of result.repos) {
      const note = localNotes[name.toLowerCase()]
      if (note && !hasServerNote.has(name.toLowerCase())) {
        await pushNote(name, note).catch(() => undefined)
        result.notes[name] = note
      }
    }
  }
  applyServer(result)
}

export async function signup(username: string, password: string, confirmMerge: (count: number) => boolean) {
  const response = await send('POST', '/auth/signup', { username, password })
  if (!response.ok) return failure(response)
  const me = (await response.json()) as AuthStateResponse
  setState({ status: 'loggedIn', username: me.username ?? username, passwordMinLength: me.passwordMinLength })
  await mergeAfterLogin(confirmMerge)
}

export async function login(username: string, password: string, confirmMerge: (count: number) => boolean) {
  const response = await send('POST', '/auth/login', { username, password })
  if (!response.ok) return failure(response)
  const me = (await response.json()) as AuthStateResponse
  setState({ status: 'loggedIn', username: me.username ?? username, passwordMinLength: me.passwordMinLength })
  await mergeAfterLogin(confirmMerge)
}

// 로그아웃해도 이 브라우저에 담은 목록은 지우지 않는다.
export async function logout() {
  await send('POST', '/auth/logout')
  const min = state.status === 'loggedIn' ? state.passwordMinLength : 15
  setState({ status: 'loggedOut', passwordMinLength: min })
}

export type DeviceSession = { id: number; createdAt: string; lastUsedAt: string | null; current: boolean }

// 비밀번호를 바꾸면 서버가 이 기기만 남기고 모두 로그아웃시킨다.
export async function changePassword(currentPassword: string, newPassword: string) {
  const response = await send('POST', '/auth/password', { currentPassword, newPassword })
  if (!response.ok) return failure(response)
}

export async function listSessions(): Promise<DeviceSession[]> {
  const response = await send('GET', '/me/sessions')
  if (!response.ok) return failure(response)
  return (await response.json()) as DeviceSession[]
}

export async function revokeSession(id: number) {
  const response = await send('DELETE', `/me/sessions/${id}`)
  if (!response.ok) return failure(response)
}

export async function revokeOtherSessions() {
  const response = await send('POST', '/me/sessions/revoke-others')
  if (!response.ok) return failure(response)
}

export async function deleteAccount(password: string) {
  const response = await send('POST', '/auth/delete', { password })
  if (!response.ok) return failure(response)
  const min = state.status === 'loggedIn' ? state.passwordMinLength : 15
  setState({ status: 'loggedOut', passwordMinLength: min })
}

// 로그인한 동안 바뀐 메모만 서버에 보낸다. 담은 목록을 먼저 보낸 뒤라야 메모를 달 수 있어서 조금 늦게 보낸다.
let noteTimer: ReturnType<typeof setTimeout> | undefined
subscribeNotes(() => {
  if (syncing || state.status !== 'loggedIn') return
  clearTimeout(noteTimer)
  noteTimer = setTimeout(() => {
    const current = getNotes()
    const names = new Set([...Object.keys(current), ...Object.keys(syncedNotes)])
    const repos = getSaved()
    for (const key of names) {
      if ((current[key] ?? '') === (syncedNotes[key] ?? '')) continue
      const name = repos.find((r) => r.toLowerCase() === key)
      if (!name) continue
      pushNote(name, current[key] ?? '').then(
        () => {
          syncedNotes = { ...syncedNotes, [key]: current[key] ?? '' }
        },
        () => undefined,
      )
    }
  }, 1200)
})

// 로그인한 동안에는 담기, 빼기를 할 때마다 마지막으로 맞춘 목록과 달라진 리포만 서버에 보낸다.
// 예전에는 목록 전체를 보냈는데, 그러면 오래 열어 둔 탭이 다른 기기에서 담은 리포(와 메모)를 지웠다.
let pushing = false
let pushAgain = false
async function pushSavedChanges() {
  // 보내는 중에 또 바뀌면 끝난 뒤 한 번 더 비교해서 보낸다.
  if (pushing) {
    pushAgain = true
    return
  }
  pushing = true
  pushAgain = false
  try {
    const current = getSaved()
    const added = current.filter((name) => !syncedSaved.some((s) => same(s, name)))
    const removed = syncedSaved.filter((name) => !current.some((c) => same(c, name)))
    for (const name of removed) {
      await pushSavedOne('remove', name)
      syncedSaved = syncedSaved.filter((s) => !same(s, name))
    }
    for (const name of added) {
      await pushSavedOne('add', name)
      syncedSaved = [name, ...syncedSaved]
    }
  } catch {
    // 실패한 리포는 맞춘 목록에 넣지 않았으므로 다음 변경 때 다시 보낸다. 이 브라우저의 목록은 그대로 남는다.
  } finally {
    pushing = false
  }
  if (pushAgain) void pushSavedChanges()
}

subscribeSaved(() => {
  if (syncing || state.status !== 'loggedIn') return
  clearTimeout(pushTimer)
  pushTimer = setTimeout(() => void pushSavedChanges(), 500)
})

// 페이지를 처음 불러올 때 한 번 로그인 상태를 확인한다. 서버에서 로그인을 꺼 두면 계정 화면이 나오지 않는다.
void loadAccount()
