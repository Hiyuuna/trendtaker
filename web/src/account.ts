import { useSyncExternalStore } from 'react'
import { getSaved, replaceSaved, subscribeSaved } from './saved'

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

async function fetchServerSaved(): Promise<string[]> {
  const response = await send('GET', '/me/saved')
  if (!response.ok) return failure(response)
  return ((await response.json()) as { repos: string[] }).repos
}

async function pushSaved(repos: string[]) {
  const response = await send('PUT', '/me/saved', { repos })
  if (!response.ok) return failure(response)
  return ((await response.json()) as { repos: string[] }).repos
}

// 다른 기기에서 바꾼 목록을 받아 온다. 받아 오는 동안 생긴 변경을 다시 서버로 보내지 않게 막는다.
async function pullSaved() {
  const repos = await fetchServerSaved()
  syncing = true
  replaceSaved(repos)
  syncing = false
}

const same = (a: string, b: string) => a.toLowerCase() === b.toLowerCase()

// 처음 로그인할 때 이 브라우저에 담아 둔 목록을 계정 목록과 합칠지 묻는다. 합치면 중복을 뺀 합집합이 된다.
async function mergeAfterLogin(confirmMerge: (count: number) => boolean) {
  const server = await fetchServerSaved()
  const local = getSaved()
  const onlyLocal = local.filter((name) => !server.some((s) => same(s, name)))
  if (onlyLocal.length > 0 && confirmMerge(onlyLocal.length)) {
    const merged = await pushSaved([...onlyLocal, ...server])
    syncing = true
    replaceSaved(merged)
    syncing = false
  } else {
    syncing = true
    replaceSaved(server)
    syncing = false
  }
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

// 로그인한 동안에는 담기, 빼기를 할 때마다 목록 전체를 서버에 보낸다. 연달아 누르면 마지막 것만 보낸다.
subscribeSaved(() => {
  if (syncing || state.status !== 'loggedIn') return
  clearTimeout(pushTimer)
  pushTimer = setTimeout(() => {
    pushSaved(getSaved()).catch(() => {
      // 실패하면 다음 변경 때 다시 보낸다. 이 브라우저의 목록은 그대로 남는다.
    })
  }, 500)
})

// 페이지를 처음 불러올 때 한 번 로그인 상태를 확인한다. 서버에서 로그인을 꺼 두면 계정 화면이 나오지 않는다.
void loadAccount()
