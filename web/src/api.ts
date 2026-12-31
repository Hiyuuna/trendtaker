export type TrendItem = {
  rank: number
  fullName: string
  htmlUrl: string
  stars: number
  gained: number
  previousRank: number | null
  forksGained: number
  issuesGained: number
  watchersGained: number | null
  language?: string | null
  topics?: string[]
  description?: string | null
  // 이 기간 안에서 처음 수집한 리포면 며칠 치 증가인지. 기간 전체를 본 리포는 없다.
  trackedDays?: number | null
}

export type TrendPeriod = 'day' | 'week' | 'month'

export type TrendSort = 'gained' | 'hot' | 'interest' | 'rate' | 'forks' | 'issues'

export type TrendResponse = {
  period: TrendPeriod
  from: string | null
  to: string | null
  items: TrendItem[]
  previousFrom: string | null
  watcherWeight: number | null
  language: string | null
}

export type LanguageCount = {
  language: string
  count: number
}

export type RisingItem = {
  rank: number
  fullName: string
  htmlUrl: string
  stars: number
  gained: number
  usualDaily: number
  ratio: number
}

export type RisingResponse = {
  from: string | null
  to: string | null
  items: RisingItem[]
}

export type TopicGroupRepo = {
  rank: number
  fullName: string
  htmlUrl: string
}

export type TopicGroup = {
  name: string
  topics: string[]
  repos: TopicGroupRepo[]
  topicRepos: number
  previousTopicRepos: number | null
}

export type LanguageTrend = {
  language: string
  count: number
  previousCount: number | null
}

export type LanguageTrendResponse = {
  from: string | null
  to: string | null
  previousFrom: string | null
  previousTo: string | null
  languages: LanguageTrend[]
}

// previousRepos는 지난주가 없으면 null, previousRank는 지난주 순위에 없던 토픽이면 null
export type TopicKeyword = {
  rank: number
  name: string
  repos: number
  previousRepos: number | null
  previousRank: number | null
}

// stars와 gained는 수집한 리포만 더한 값이다
export type OwnerRank = {
  rank: number
  login: string
  htmlUrl: string
  organization: boolean
  repos: number
  stars: number
  gained: number
  topRepo: string
}

// hotPeople, risingPeople은 조직을 뺀 순위
export type OwnerRankResponse = {
  from: string | null
  to: string | null
  hot: OwnerRank[]
  rising: OwnerRank[]
  hotPeople: OwnerRank[]
  risingPeople: OwnerRank[]
}

export type TopicGroupResponse = {
  from: string | null
  to: string | null
  groups: TopicGroup[]
  previousFrom: string | null
  previousTo: string | null
  // 예전 서버 응답에는 없을 수 있다
  keywords?: TopicKeyword[]
}

export type SearchItem = {
  rank: number
  fullName: string
  htmlUrl: string
  description: string | null
  language: string | null
  stars: number
  gained: number
  score: number
  topics: string[]
}

export type SearchResponse = {
  query: string
  items: SearchItem[]
  trend: boolean
}

export type HistoryPoint = {
  date: string
  stars: number
  forks: number
}

// 직접 수집하기 전 구간. GitHub의 별 누른 시각으로 추정한 누적 별 수.
export type EstimatedPoint = {
  date: string
  stars: number
}

export type RepoHistory = {
  fullName: string
  htmlUrl: string
  description: string | null
  language: string | null
  points: HistoryPoint[]
}

export type Standing = {
  rank: number | null
  gained: number | null
}

export type DailyRank = {
  date: string
  rank: number | null
}

export type RepoDetail = {
  fullName: string
  htmlUrl: string
  description: string | null
  language: string | null
  topics: string[]
  stars: number | null
  day: Standing
  week: Standing
  month: Standing
  points: HistoryPoint[]
  ranks: DailyRank[]
  bestRank: number | null
  rankedDays: number
  relatedGroup: string | null
  related: TopicGroupRepo[]
  estimated?: EstimatedPoint[]
  // 예전 서버 응답이나 예전에 수집한 리포에는 없을 수 있다
  ownerType?: string | null
  createdAt?: string | null
  license?: string | null
}

export type PickItem = {
  pickedOn: string
  fullName: string
  description: string | null
  descriptionKo: string | null
  language: string | null
  topics: string[]
  createdAt: string
  source: 'rising' | 'daily'
  sourceRank: number
  stars: number
  gained: number
  usualDaily: number | null
  ratio: number | null
  gained7d: number | null
  forksGained: number | null
  forksGained7d: number | null
  openPrs: number | null
  openIssues: number | null
  sponsors: number | null
  gainedWeekAfter?: number | null
  slot?: number
  visibleFrom?: string | null
}

export type LastCollect = {
  status: string
  startedAt: string
  finishedAt: string | null
  discovered: number | null
  tracked: number | null
  failed: number | null
}

export type Freshness = {
  dataDate: string | null
  lastSuccessAt: string | null
  stale: boolean
}

export type StatusResponse = {
  name: string
  version: string
  time: string
  lastCollect: LastCollect | null
  freshness: Freshness | null
}

async function get<T>(path: string): Promise<T> {
  const response = await fetch(path)
  if (!response.ok) throw new Error(`${response.status} ${response.statusText}`)
  return response.json() as Promise<T>
}

export type ChronicleRepoDays = { fullName: string; days: number; bestRank: number }

export type ChronicleField = { name: string; repos: number; previousRepos: number | null }

export type DayHeat = {
  day: string
  level: 'QUIET' | 'NORMAL' | 'BUSY'
  gained: number
  usualGained: number
  newcomers: number
}

export type CalendarDay = {
  day: string
  gained: number
  heat: DayHeat | null
  items: { rank: number; fullName: string; gained: number; entered: boolean }[]
}

export type ChronicleChapter = {
  month: string
  firstDay: string | null
  lastDay: string | null
  days: number
  repos: number
  champions: { day: string; fullName: string; gained: number }[]
  championCounts: ChronicleRepoDays[]
  newcomers: { fullName: string; firstSeenOn: string; bestRank: number; days: number }[]
  stayers: ChronicleRepoDays[]
  languages: ChronicleField[]
  topics: ChronicleField[]
  calendar: CalendarDay[]
  weeklies: AiWeeklyResponse[]
  previousMonth: string | null
  nextMonth: string | null
}

export type DexEntry = {
  no: number
  fullName: string
  language: string | null
  firstDay: string
  lastDay: string
  days: number
  bestRank: number
  wins: number
  peakGain: number
  stars: number
}

export type ChronicleDex = { total: number; firstDay: string | null; lastDay: string | null; entries: DexEntry[] }

export function fetchDayHeat() {
  return get<{ heat: DayHeat | null }>('/chronicle/heat')
}

export function fetchChronicleIndex() {
  return get<{ months: string[] }>('/chronicle')
}

export function fetchChronicleChapter(month: string) {
  return get<ChronicleChapter>(`/chronicle/${encodeURIComponent(month)}`)
}

export function fetchChronicleDex() {
  return get<ChronicleDex>('/chronicle/dex')
}

export function fetchTrending(
  period: TrendPeriod = 'day',
  sort: TrendSort = 'gained',
  language = '',
  limit = 30,
  newOnly = false,
) {
  const params = new URLSearchParams({ period, sort, limit: String(limit) })
  if (language) params.set('language', language)
  if (newOnly) params.set('new', 'true')
  return get<TrendResponse>(`/trending?${params}`)
}

export function fetchLanguages(limit?: number) {
  return get<LanguageCount[]>(limit ? `/trending/languages?limit=${limit}` : '/trending/languages')
}

export function fetchRising(limit = 30) {
  return get<RisingResponse>(`/trending/rising?limit=${limit}`)
}

// 일간 1~5위와 오늘의 리포가 왜 떴는지 AI가 쓴 두 문장. 서버가 하루 한 번 만들어 저장한 것만 온다.
export type AiSummaryItem = { fullName: string; summary: string; signals: string[]; summaryEn?: string | null }

export type AiSummaryResponse = { day: string | null; model: string | null; items: AiSummaryItem[] }

export function fetchAiSummaries() {
  return get<AiSummaryResponse>('/ai/summaries')
}

// 주간 리포트: 주간 상위 리포를 AI가 리포마다 한 단락씩 풀어 쓴 글. 서버가 일주일에 한 번 만들어 저장한 것만 온다.
// 아직 없으면 items가 비어 있다. intro는 그 주 흐름 한두 문장이고 없을 수 있다.
export type AiWeeklyItem = {
  rank: number
  fullName: string
  htmlUrl: string
  starsGained: number
  body: string
  bodyEn?: string | null
  signals: string[]
}

export type AiWeeklyResponse = {
  from: string | null
  to: string | null
  intro?: string | null
  introEn?: string | null
  model?: string | null
  items: AiWeeklyItem[]
}

export function fetchAiWeekly() {
  return get<AiWeeklyResponse>('/ai/weekly')
}

// 별 증가 순위 안에 며칠 연속 들었는지. tier가 TOP이면 상위 10위, RANK이면 100위 기준이다.
// active가 false면 이미 끊긴 기록이고 lastOn까지 이어졌다.
export type StreakItem = {
  fullName: string
  tier: 'TOP' | 'RANK'
  days: number
  startedOn: string
  lastOn: string
  active: boolean
}

export type StreakResponse = { day: string | null; items: StreakItem[] }

export function fetchStreaks() {
  return get<StreakResponse>('/trending/streaks')
}

export function fetchPicks(limit = 30) {
  return get<PickItem[]>(`/picks?limit=${limit}`)
}

export function fetchLanguageTrend() {
  return get<LanguageTrendResponse>('/trending/languages/weekly')
}

export function fetchOwners() {
  return get<OwnerRankResponse>('/trending/owners')
}

export function fetchTopics() {
  return get<TopicGroupResponse>('/trending/topics')
}

export function fetchSearch(query: string, trend: boolean, limit = 10) {
  const params = new URLSearchParams({ q: query, trend: String(trend), limit: String(limit) })
  return get<SearchResponse>(`/search?${params}`)
}

export function fetchHistory(fullName: string) {
  const [owner, name] = fullName.split('/')
  return get<RepoHistory>(`/repos/${encodeURIComponent(owner)}/${encodeURIComponent(name)}/history`)
}

export function fetchDetail(fullName: string) {
  const [owner, name] = fullName.split('/')
  return get<RepoDetail>(`/repos/${encodeURIComponent(owner)}/${encodeURIComponent(name)}`)
}

export function fetchStatus() {
  return get<StatusResponse>('/status')
}

// 수집 현황(data) 화면용
export type RunSummary = {
  status: string
  startedAt: string
  finishedAt: string | null
  tracked: number | null
  failed: number | null
  discovered: number | null
  failureRatio: number | null
  durationSeconds: number | null
  alreadyCaptured: number | null
}

export type DayCount = {
  day: string
  count: number
}

export function fetchRuns() {
  return get<RunSummary[]>('/status/runs')
}

export function fetchDays() {
  return get<DayCount[]>('/status/days')
}

export type UntrackedReason = 'QUIET' | 'FAILED' | 'RATE_LIMITED' | 'NEW'

export type UntrackedResponse = {
  day: string | null
  repos: number
  captured: number
  reasons: { reason: UntrackedReason; count: number }[]
  // GitHub에서 사라진 리포 수(누적). 화면에는 띄우지 않는다.
  gone?: number
}

export function fetchUntracked() {
  return get<UntrackedResponse>('/status/untracked')
}

export type SavedItem = {
  fullName: string
  tracked: boolean
  htmlUrl: string | null
  description: string | null
  language: string | null
  stars: number | null
  gainedDay: number | null
  gainedWeek: number | null
  dayRank: number | null
  capturedOn: string | null
}

export type SavedFeedResponse = {
  date: string | null
  items: SavedItem[]
}

// 담은 목록은 주소에 넣지 않고 요청 본문으로 보낸다. 주소는 서버 접속 로그에 남기 때문이다.
export async function fetchSaved(repos: string[]): Promise<SavedFeedResponse> {
  const response = await fetch('/saved', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ repos }),
    cache: 'no-store',
  })
  if (!response.ok) throw new Error(`${response.status} ${response.statusText}`)
  return response.json() as Promise<SavedFeedResponse>
}
