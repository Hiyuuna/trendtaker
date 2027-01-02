import { Fragment, useEffect, useMemo, useState } from 'react'
import {
  fetchLanguages,
  fetchPicks,
  fetchAiSummaries,
  fetchAiWeekly,
  fetchDayHeat,
  fetchStreaks,
  fetchRising,
  fetchStatus,
  fetchTrending,
  type LanguageCount,
  type PickItem,
  type RisingResponse,
  type StreakItem,
  type StatusResponse,
  type TrendItem,
  type TrendPeriod,
  type TrendResponse,
  type TrendSort,
  fetchOwners,
  fetchTopics,
  type OwnerRankResponse,
  type TopicKeyword,
  type AiSummaryItem,
  type AiWeeklyResponse,
  type DayHeat,
} from './api'
import { shortDate } from './date'
import { LANGS, useT, type Key } from './i18n'
import { THEME_ICON, useTheme } from './theme'
import RepoHistory from './RepoHistory'
import Pick from './Pick'
import { markPickOpened, openedPick } from './pickUtil'
import Search from './Search'
import Keywords from './Keywords'
import Owners from './Owners'
import Saved from './SavedView'
import Community from './Community'
import { useOnline } from './presence'
import SaveButton from './SaveButton'
import { importedOnLoad, useSaved } from './saved'
import Topics from './Topics'
import DataView from './DataView'
import Chronicle, { CHRONICLE_HASH } from './Chronicle'
import './App.css'

type View = TrendPeriod | 'rising' | 'pick' | 'topics' | 'search' | 'saved' | 'community' | 'chronicle' | 'data'

const VIEWS: { value: View; label: Key; subtitle: Key }[] = [
  { value: 'day', label: 'view.day', subtitle: 'sub.day' },
  { value: 'week', label: 'view.week', subtitle: 'sub.week' },
  { value: 'month', label: 'view.month', subtitle: 'sub.month' },
  { value: 'rising', label: 'view.rising', subtitle: 'sub.rising' },
  { value: 'pick', label: 'view.pick', subtitle: 'sub.pick' },
  { value: 'topics', label: 'view.topics', subtitle: 'sub.topics' },
  { value: 'search', label: 'view.search', subtitle: 'sub.search' },
  { value: 'saved', label: 'view.saved', subtitle: 'sub.saved' },
  { value: 'chronicle', label: 'view.chronicle', subtitle: 'sub.chronicle' },
  { value: 'community', label: 'view.community', subtitle: 'sub.community' },
  { value: 'data', label: 'view.data', subtitle: 'sub.data' },
]

const SORTS: { value: TrendSort; label: Key }[] = [
  { value: 'gained', label: 'sort.gained' },
  { value: 'hot', label: 'sort.hot' },
  { value: 'interest', label: 'sort.interest' },
  { value: 'rate', label: 'sort.rate' },
  { value: 'forks', label: 'sort.forks' },
  { value: 'issues', label: 'sort.issues' },
]

// 검색, 소통 탭 앞에 붙는 작은 아이콘. 선 색은 로고와 같은 하늘색에서 민트로 가는 그라데이션이다.
function TabIcon({ children }: { children: React.ReactNode }) {
  return (
    <svg className="tab-icon" viewBox="0 0 24 24" fill="none" stroke="url(#tab-icon-gradient)" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <defs>
        <linearGradient id="tab-icon-gradient" x1="0" y1="1" x2="1" y2="0">
          <stop offset="0" stopColor="#4dabf7" />
          <stop offset="1" stopColor="#38d9a9" />
        </linearGradient>
      </defs>
      {children}
    </svg>
  )
}

function SearchIcon() {
  return (
    <TabIcon>
      <circle cx="11" cy="11" r="6.5" />
      <path d="m16 16 4.5 4.5" />
    </TabIcon>
  )
}

function MailIcon() {
  return (
    <TabIcon>
      <rect x="3" y="5.5" width="18" height="13" rx="2.5" />
      <path d="m4 7.5 8 6 8-6" />
    </TabIcon>
  )
}

const numberFormat = new Intl.NumberFormat('ko-KR')

const MONTH_DAYS = 30
// 서버의 TrendService.NEW_REPO_DAYS와 같은 값
const NEW_REPO_DAYS = 30
// 이 폭부터 키워드와 주인 순위를 순위 표 옆에 둔다. App.css의 같은 값과 맞춘다.
const SIDE_QUERY = '(min-width: 1080px)'

// 월간은 30일치가 쌓이기 전까지 가장 오래된 기록부터 계산하므로 실제 일수를 같이 보여 준다.
function spanDays(from: string, to: string) {
  return Math.round((Date.parse(to) - Date.parse(from)) / 86_400_000)
}

function formatTime(value: string, locale: string) {
  return new Date(value).toLocaleString(locale, { dateStyle: 'medium', timeStyle: 'short' })
}

// 수집은 하루 한 번이라, 그날 수집 전에는 어제 순위가 떠 있다. 보는 사람의 날짜로 오늘인지 가린다.
function isToday(day: string) {
  const now = new Date()
  return day >= [now.getFullYear(), now.getMonth() + 1, now.getDate()].map((n) => String(n).padStart(2, '0')).join('-')
}

function signed(value: number | null) {
  if (value == null) return '-'
  return value > 0 ? `+${numberFormat.format(value)}` : numberFormat.format(value)
}

function growthRate(item: TrendItem) {
  const before = item.stars - item.gained
  if (before <= 0) return '-'
  return `${((item.gained / before) * 100).toFixed(1)}%`
}

// 리포 이름을 크게, 주인을 그 밑에 작은 회색으로 보여 준다. 주인이 따로 보여서 누가 만들었는지 바로 알 수 있다.
// 서버가 근거가 모자랄 때 저장하는 문장(SummaryPrompt.NO_CLEAR_REASON)과 같아야 한다.
const AI_NO_CLEAR_REASON = '뚜렷한 이유는 데이터에서 확인되지 않습니다.'

function RepoName({ fullName }: { fullName: string }) {
  const slash = fullName.indexOf('/')
  if (slash < 0) return <span className="repo-main">{fullName}</span>
  return (
    <>
      <span className="repo-main">{fullName.slice(slash + 1)}</span>
      <span className="repo-owner">{fullName.slice(0, slash)}</span>
    </>
  )
}

// 별 증가 순위 안에 5일 이상 연속으로 든 리포에 붙는 배지. 끊긴 기록은 끝난 날짜를 같이 보여 준다.
function StreakBadge({ item }: { item?: StreakItem }) {
  const { t } = useT()
  if (!item) return null
  const top = item.tier === 'TOP'
  const [, month, day] = item.lastOn.split('-')
  return (
    <span
      className={`streak-badge${top ? ' top' : ''}${item.active ? '' : ' ended'}`}
      title={t(top ? 'streak.topNote' : 'streak.note')}
    >
      {item.active
        ? t(top ? 'streak.top' : 'streak.days', { count: item.days })
        : t(top ? 'streak.topEnded' : 'streak.daysEnded', { count: item.days, date: `${Number(month)}.${Number(day)}` })}
    </span>
  )
}

function rankChange(item: TrendItem, compared: boolean) {
  if (!compared) return null
  if (item.previousRank == null) return <span className="change new">NEW</span>
  const diff = item.previousRank - item.rank
  if (diff > 0) return <span className="change up">▲{diff}</span>
  if (diff < 0) return <span className="change down">▼{-diff}</span>
  return <span className="change same">–</span>
}

// 보조 정보는 실패하면 5초, 15초 뒤에 다시 불러온다.
const RETRY_DELAYS_MS = [5_000, 15_000]
// 순위표는 화면의 본문이라 조금 더 빨리, 한 번만 다시 불러온다. 서버는 순위 계산이 밀리면 503으로 바로 돌려보낸다.
const TABLE_RETRY_MS = [3_000]

function withRetry<T>(load: () => Promise<T>, delays: number[] = RETRY_DELAYS_MS): Promise<T> {
  return load().catch((error: unknown) => {
    const [wait, ...rest] = delays
    if (wait === undefined) throw error
    // 모두가 똑같이 5초 뒤에 다시 물으면 서버가 숨을 돌리는 순간 또 몰린다. 최대 절반까지 무작위로 늦춰 흩어 놓는다.
    const spread = wait * (1 + Math.random() / 2)
    return new Promise<T>((resolve, reject) => {
      setTimeout(() => withRetry(load, rest).then(resolve, reject), spread)
    })
  })
}

function App() {
  const onlineNow = useOnline()
  const { lang, setLang, locale, t } = useT()
  const { theme, toggle: toggleTheme } = useTheme()
  // 다른 기기에서 만든 링크(?saved=)로 들어오면 관심 리포 탭부터 연다.
  const [view, setView] = useState<View>(importedOnLoad > 0 ? 'saved' : location.hash.startsWith(CHRONICLE_HASH) ? 'chronicle' : 'day')
  const [selected, setSelected] = useState<string | null>(null)
  const [chosenSort, setSort] = useState<TrendSort>('gained')
  const [language, setLanguage] = useState('')
  const [newOnly, setNewOnly] = useState(false)
  const [languages, setLanguages] = useState<LanguageCount[]>([])
  const sort: TrendSort = view === 'day' && chosenSort === 'hot' ? 'gained' : chosenSort
  const sorts = SORTS.filter((o) => o.value !== 'hot' || view !== 'day')
  const [trend, setTrend] = useState<TrendResponse | null>(null)
  const [rising, setRising] = useState<RisingResponse | null>(null)
  const [loaded, setLoaded] = useState<string | null>(null)
  const [status, setStatus] = useState<StatusResponse | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [picks, setPicks] = useState<PickItem[] | null>(null)
  const [picksError, setPicksError] = useState<string | null>(null)
  const [opened, setOpened] = useState<string | null>(openedPick)
  const [keywords, setKeywords] = useState<TopicKeyword[]>([])
  const [owners, setOwners] = useState<OwnerRankResponse | null>(null)
  const [expanded, setExpanded] = useState<string | null>(null)
  const [sideBySide] = useState(() => window.matchMedia(SIDE_QUERY).matches)
  const [searchRequest, setSearchRequest] = useState<{ query: string; id: number } | null>(null)
  // 검색 결과가 없을 때 제보 화면으로 넘어가며 채워 둘 리포 이름
  const [repoSuggestion, setRepoSuggestion] = useState<{ fullName: string; id: number } | null>(null)
  const savedList = useSaved()
  // 리포 이름으로 AI 요약을 찾는다. 보조 정보라 불러오지 못하면 요약 없이 보여 준다.
  const [aiItems, setAiItems] = useState<AiSummaryItem[]>([])
  // 요약을 쓴 날짜. 서버는 요약이 있는 가장 최근 날의 것을 주므로, 오늘 요약이 아직 없으면 어제 것이 온다.
  // 순위표의 날짜와 다르면 어제 숫자로 쓴 문장이 오늘 순위에 붙으므로 보여 주지 않는다.
  const [aiDay, setAiDay] = useState<string | null>(null)
  // 영어 화면에서는 영어 요약을 보여 주고, 아직 없으면 한국어 요약을 보여 준다.
  const aiSummaries = useMemo(
    () =>
      new Map(
        aiItems
          // 근거가 모자랄 때 쓰는 정해진 문장은 읽을 내용이 없어서 화면에 내보내지 않는다.
          .filter((item) => item.summary !== AI_NO_CLEAR_REASON)
          .map((item) => [item.fullName, lang === 'en' ? item.summaryEn ?? item.summary : item.summary]),
      ),
    [aiItems, lang],
  )
  // 주간 순위표 위에 두는 AI 글. 보조 정보라 불러오지 못하거나 아직 없으면 순위표만 보여 준다.
  const [aiWeekly, setAiWeekly] = useState<AiWeeklyResponse | null>(null)
  const weeklyItems = aiWeekly?.items ?? []
  const weeklyIntro = lang === 'en' ? aiWeekly?.introEn ?? aiWeekly?.intro : aiWeekly?.intro
  // 일간 순위 위의 화제성 한 줄. 보조 정보라 없으면 순위표만 보여 준다.
  const [heat, setHeat] = useState<DayHeat | null>(null)
  // 리포 이름으로 스트릭 배지를 찾는다. 보조 정보라 불러오지 못하면 배지 없이 보여 준다.
  const [streaks, setStreaks] = useState<Map<string, StreakItem>>(new Map())

  useEffect(() => {
    fetchStatus()
      .then(setStatus)
      .catch(() => setStatus(null))
    fetchLanguages()
      .then(setLanguages)
      .catch(() => setLanguages([]))
    fetchPicks()
      .then(setPicks)
      .catch((e: Error) => setPicksError(e.message))
    // 키워드는 보조 정보라, 불러오지 못하면 그 칸만 보여 주지 않는다.
    withRetry(fetchTopics)
      .then((result) => setKeywords(result.keywords ?? []))
      .catch(() => setKeywords([]))
    withRetry(fetchOwners)
      .then(setOwners)
      .catch(() => setOwners(null))
    withRetry(fetchAiSummaries)
      .then((result) => {
        setAiItems(result.items)
        setAiDay(result.day)
      })
      .catch(() => setAiItems([]))
    withRetry(fetchAiWeekly)
      .then(setAiWeekly)
      .catch(() => setAiWeekly(null))
    withRetry(fetchDayHeat)
      .then((result) => setHeat(result.heat))
      .catch(() => setHeat(null))
    withRetry(fetchStreaks)
      .then((result) => setStreaks(new Map(result.items.map((item) => [item.fullName, item]))))
      .catch(() => setStreaks(new Map()))
  }, [])

  useEffect(() => {
    if (view === 'search' || view === 'topics' || view === 'pick' || view === 'saved' || view === 'community' || view === 'chronicle' || view === 'data') return
    let cancelled = false
    const key = `${view}:${sort}:${language}:${newOnly}`
    const load =
      view === 'rising'
        ? withRetry(fetchRising, TABLE_RETRY_MS).then((result) => {
            if (!cancelled) setRising(result)
          })
        : withRetry(() => fetchTrending(view, sort, language, 30, newOnly), TABLE_RETRY_MS).then((result) => {
            if (!cancelled) setTrend(result)
          })
    load
      .then(() => {
        if (cancelled) return
        setLoaded(key)
        setError(null)
      })
      .catch((e: Error) => {
        if (!cancelled) setError(e.message)
      })
    return () => {
      cancelled = true
    }
  }, [view, sort, language, newOnly])

  const current = VIEWS.find((v) => v.value === view) ?? VIEWS[0]
  const standalone =
    view === 'search' || view === 'topics' || view === 'pick' || view === 'saved' || view === 'community' || view === 'chronicle' || view === 'data'
  const loading = !standalone && !error && loaded !== `${view}:${sort}:${language}:${newOnly}`
  const shown = view === 'rising' ? rising : standalone ? null : trend

  // 옆에 둘 것이 하나도 없으면 순위 표를 예전 폭 그대로 둔다.
  const hasSide = keywords.length > 0 || (owners != null && owners.hot.length + owners.rising.length > 0)
  const lastCollect = status?.lastCollect
  const freshness = status?.freshness ?? null
  const latestPick = picks?.[0] ?? null
  const showPickBadge = latestPick != null && opened !== latestPick.pickedOn && view !== 'pick'

  // 이름을 누르면 GitHub가 아니라 상세 화면을 연다. Cmd, Ctrl, Shift나 가운데 클릭은 원래대로 새 탭에서 GitHub를 연다.
  function openDetail(e: React.MouseEvent, fullName: string) {
    e.stopPropagation()
    if (e.metaKey || e.ctrlKey || e.shiftKey || e.button !== 0) return
    e.preventDefault()
    setSelected(fullName)
  }

  // 좁은 화면에서 줄을 누르면 숨긴 값을 그 줄 밑에 펼친다. 넓은 화면에서는 펼칠 칸이 CSS로 숨어 있다.
  function toggleRow(fullName: string) {
    setExpanded((prev) => (prev === fullName ? null : fullName))
  }

  function searchKeyword(query: string) {
    setSearchRequest((prev) => ({ query, id: (prev?.id ?? 0) + 1 }))
    setView('search')
  }

  function suggestRepo(fullName: string) {
    setRepoSuggestion((prev) => ({ fullName, id: (prev?.id ?? 0) + 1 }))
    setView('community')
  }

  function openPick() {
    setView('pick')
    if (latestPick) {
      markPickOpened(latestPick.pickedOn)
      setOpened(latestPick.pickedOn)
    }
  }

  return (
    <main className={view === 'search' || (!standalone && hasSide) ? 'page wide' : 'page'}>
      <header className="header">
        <h1>
          <img src="/favicon.svg" alt="" className="logo" />
          trendtaker
          <span className="lang-switch" role="group" aria-label={t('aria.displayLang')}>
            {LANGS.map((l) => (
              <button
                key={l.value}
                type="button"
                className={l.value === lang ? 'lang-option active' : 'lang-option'}
                aria-pressed={l.value === lang}
                onClick={() => setLang(l.value)}
              >
                {l.label}
              </button>
            ))}
            <button
              type="button"
              className="theme-toggle"
              title={t(`theme.${theme}`)}
              aria-label={t(`theme.${theme}`)}
              onClick={toggleTheme}
            >
              {THEME_ICON[theme]}
            </button>
          </span>
        </h1>
        {view !== 'data' && <p className="subtitle">{t(current.subtitle)}</p>}
        {!loading && shown?.from && shown.to && (
          <p className="period">
            {shown.from} → {shown.to}
            {view === 'month' && spanDays(shown.from, shown.to) < MONTH_DAYS &&
              `, ${t('period.partial', { days: spanDays(shown.from, shown.to) })}`}
          </p>
        )}
        {!loading && view !== 'rising' && !standalone && sort === 'interest' && trend?.watcherWeight != null && trend.watcherWeight > 0 && (
          <p className="period">{t('watchWeight', { weight: trend.watcherWeight.toFixed(1) })}</p>
        )}
      </header>

      <nav className="tabs" aria-label={t('aria.period')}>
        <button
          type="button"
          className={view === 'pick' ? 'tab pick-tab active' : 'tab pick-tab'}
          aria-pressed={view === 'pick'}
          onClick={openPick}
        >
          {t('view.pick')}
          {showPickBadge && <span className="pick-tab-badge">click!</span>}
        </button>
        <span className="tabs-divider" aria-hidden="true" />
        {VIEWS.filter((v) => v.value !== 'pick' && v.value !== 'data').map((v) => (
          <button
            key={v.value}
            type="button"
            className={`tab${v.value === 'chronicle' ? ' chronicle-tab' : ''}${v.value === view ? ' active' : ''}`}
            aria-pressed={v.value === view}
            onClick={() => {
              // 탭으로 검색에 들어오면 전에 누른 키워드를 다시 검색하지 않는다. 제보 칸도 비우고 맨 위에서 연다.
              setSearchRequest(null)
              setRepoSuggestion(null)
              setView(v.value)
            }}
          >
            {v.value === 'search' && <SearchIcon />}
            {v.value === 'community' && <MailIcon />}
            {t(v.label)}
            {v.value === 'saved' && savedList.length > 0 && ` ${savedList.length}`}
          </button>
        ))}
        <button
          type="button"
          className={view === 'data' ? 'tab data-tab active' : 'tab data-tab'}
          aria-pressed={view === 'data'}
          onClick={() => setView('data')}
        >
          {t('view.data')}
        </button>
      </nav>

      {latestPick && view !== 'pick' && (
        <button type="button" className="pick-teaser" onClick={openPick}>
          ↑ {t('pick.today')} <span className="pick-teaser-name">{latestPick.fullName}</span>,{' '}
          {latestPick.source === 'rising' && latestPick.ratio != null
            ? t('pick.risingTeaser', { ratio: latestPick.ratio.toFixed(1) })
            : t('pick.dailyTeaser', { rank: latestPick.sourceRank })}
        </button>
      )}

      {view === 'search' && (
        <Search
          // 같은 키워드를 다시 눌러도 새로 검색하도록 요청 번호로 화면을 다시 만든다.
          key={searchRequest?.id ?? 0}
          onShowHistory={setSelected}
          keywords={keywords.map((k) => k.name)}
          initialQuery={searchRequest?.query ?? ''}
          onSuggestRepo={suggestRepo}
        />
      )}

      {view === 'topics' && <Topics onShowHistory={setSelected} />}

      {view === 'pick' && <Pick picks={picks} error={picksError} onShowHistory={setSelected} summaries={aiSummaries} />}

      {view === 'saved' && importedOnLoad > 0 && <p className="period">{t('saved.imported', { count: importedOnLoad })}</p>}
      {view === 'saved' && <Saved onShowHistory={setSelected} />}

      {view === 'data' && <DataView />}

      {view === 'chronicle' && <Chronicle onShowHistory={setSelected} />}

      {view === 'community' && (
        <Community key={repoSuggestion?.id ?? 0} initialRepo={repoSuggestion?.fullName ?? ''} focusRepo={repoSuggestion !== null} />
      )}

      {!standalone && (
        <div className={hasSide ? 'layout with-side' : 'layout'}>
        <div className="layout-keywords">
          <Keywords keywords={keywords} onSearch={searchKeyword} defaultOpen={sideBySide} />
        </div>
        <div className="layout-main">
      {view !== 'rising' && !standalone && (
        <nav className="sorts" aria-label={t('aria.sort')}>
          {sorts.map((o) => (
            <button
              key={o.value}
              type="button"
              className={o.value === sort ? 'sort active' : 'sort'}
              aria-pressed={o.value === sort}
              onClick={() => setSort(o.value)}
            >
              {t(o.label)}
            </button>
          ))}
          {languages.length > 0 && (
            <select
              className="language"
              aria-label={t('aria.language')}
              value={language}
              onChange={(e) => setLanguage(e.target.value)}
            >
              <option value="">{t('allLanguages')}</option>
              {languages.map((l) => (
                <option key={l.language} value={l.language}>
                  {l.language}
                </option>
              ))}
            </select>
          )}
          <label className="new-only" title={t('newOnly.hint', { days: NEW_REPO_DAYS })}>
            <input type="checkbox" checked={newOnly} onChange={(e) => setNewOnly(e.target.checked)} />
            <svg className="new-only-icon" viewBox="0 0 16 16" width="14" height="14" aria-hidden="true">
              <path d="M8 14V8.5" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" />
              <path d="M8 9C8 5.8 10.2 3.6 14 3.5C14 6.9 11.7 9 8 9Z" fill="currentColor" />
              <path d="M8 10.5C8 8.3 6.4 6.8 3 6.7C3 9.1 4.9 10.5 8 10.5Z" fill="currentColor" opacity="0.6" />
            </svg>
            {t('newOnly')}
            <span className="new-only-hint">{t('newOnly.hint', { days: NEW_REPO_DAYS })}</span>
          </label>
        </nav>
      )}
        {error && <p className="message">{t('loadFailed', { error })}</p>}
        {loading && <p className="message">{t('loading')}</p>}
        {!loading && shown && shown.items.length === 0 && (
          <p className="message">
            {view === 'rising'
              ? t('empty.rising')
              : language
                ? t('empty.language', { language })
                : t('empty.noData')}
          </p>
        )}

        {/* 전체 일간 순위로 잰 값이라, 정렬이나 필터를 바꾼 표나 다른 날의 표 위에는 두지 않는다. */}
        {!loading && view === 'day' && sort === 'gained' && !language && !newOnly && heat && trend?.to === heat.day && (
          <p className="day-heat">
            <strong>{t(`heat.${isToday(heat.day) ? 'today' : 'past'}.${heat.level}`, { date: shortDate(heat.day, locale) })}</strong>
            <span>
              {t('heat.detail', {
                gained: numberFormat.format(heat.gained),
                usual: numberFormat.format(heat.usualGained),
                newcomers: heat.newcomers,
              })}
            </span>
          </p>
        )}

        {/* 글은 전체 주간 순위(별 증가순, 필터 없음)를 보고 쓴 것이라, 정렬이나 필터를 바꾼 표 위에는 두지 않는다. */}
        {/* 다 펼쳐 두면 좁은 화면에서 순위표가 한참 밀려서, 제목과 흐름 한 줄만 보이고 누르면 문서처럼 펼쳐진다. */}
        {!loading && view === 'week' && sort === 'gained' && !language && !newOnly && weeklyItems.length > 0 && aiWeekly?.from && aiWeekly.to &&
          trend && trend.items.length > 0 && (
          <details className="ai-weekly">
            <summary>
              <span className="ai-tag">{t('ai.tag')}</span>
              <span className="ai-weekly-title">{t('ai.weekly', { count: weeklyItems.length })}</span>
              <span className="ai-weekly-open">{t('ai.weeklyOpen')}</span>
              {weeklyIntro && <span className="ai-weekly-intro">{weeklyIntro}</span>}
            </summary>
            <ol className="ai-weekly-list">
              {weeklyItems.map((item) => (
                <li key={item.fullName}>
                  <h3>
                    <span className="ai-weekly-rank">{item.rank}</span>
                    <a href={item.htmlUrl} target="_blank" rel="noreferrer">
                      {item.fullName}
                    </a>
                    <span className="ai-weekly-gain">+{numberFormat.format(item.starsGained)}</span>
                  </h3>
                  <p>{lang === 'en' ? item.bodyEn ?? item.body : item.body}</p>
                </li>
              ))}
            </ol>
            <p className="ai-weekly-note">{t('ai.weeklyNote', { from: aiWeekly.from, to: aiWeekly.to })}</p>
          </details>
        )}

        {!loading && view === 'rising' && rising && rising.items.length > 0 && (
          <table className="table">
            <thead>
              <tr>
                <th className="num">#</th>
                <th>{t('col.repo')}</th>
                <th className="num col-opt">{t('col.stars')}</th>
                <th className="num">{t('col.gained')}</th>
                <th className="num col-opt">{t('col.usual')}</th>
                <th className="num">{t('col.ratio')}</th>
              </tr>
            </thead>
            <tbody>
              {rising.items.map((item) => (
                <Fragment key={item.fullName}>
                <tr
                  className={expanded === item.fullName ? 'row open' : 'row'}
                  aria-expanded={expanded === item.fullName}
                  onClick={() => toggleRow(item.fullName)}
                >
                  <td className="num rank">{item.rank}</td>
                  <td className="repo">
                    {/* 이름이 길어도 하트가 다음 줄로 떨어지지 않게 한 줄로 묶는다. 줄어드는 쪽은 이름이다. */}
                    <span className="repo-line">
                      <a href={item.htmlUrl} target="_blank" rel="noreferrer" onClick={(e) => openDetail(e, item.fullName)}>
                        <RepoName fullName={item.fullName} />
                      </a>
                      <StreakBadge item={streaks.get(item.fullName)} />
                      <span className="repo-actions" onClick={(e) => e.stopPropagation()}>
                        <SaveButton fullName={item.fullName} />
                      </span>
                    </span>
                  </td>
                  <td className="num col-opt">{numberFormat.format(item.stars)}</td>
                  <td className="num gained">+{numberFormat.format(item.gained)}</td>
                  <td className="num col-opt">{numberFormat.format(item.usualDaily)}</td>
                  <td className="num ratio">×{item.ratio.toFixed(1)}</td>
                </tr>
                {expanded === item.fullName && (
                  <tr className="row-more">
                    <td colSpan={6}>
                      <dl className="row-more-list">
                        <div><dt>{t('col.stars')}</dt><dd>{numberFormat.format(item.stars)}</dd></div>
                        <div><dt>{t('col.usual')}</dt><dd>{numberFormat.format(item.usualDaily)}</dd></div>
                      </dl>
                    </td>
                  </tr>
                )}
                </Fragment>
              ))}
            </tbody>
          </table>
        )}

        {!loading && view !== 'rising' && trend && trend.items.length > 0 && (
          <table className="table">
            <thead>
              <tr>
                <th className="num">#</th>
                <th className="num col-opt">{t('col.change')}</th>
                <th>{t('col.repo')}</th>
                <th className="num col-opt">{t('col.stars')}</th>
                <th className="num">{t('col.gained')}</th>
                <th className="num col-opt">{t('col.rate')}</th>
                <th className="num col-opt">{t('col.forks')}</th>
                {sort === 'interest' && <th className="num col-opt">{t('col.watchers')}</th>}
                {sort === 'issues' && <th className="num col-opt">{t('col.issues')}</th>}
              </tr>
            </thead>
            <tbody>
              {trend.items.map((item) => (
                <Fragment key={item.fullName}>
                <tr
                  className={expanded === item.fullName ? 'row open' : 'row'}
                  aria-expanded={expanded === item.fullName}
                  onClick={() => toggleRow(item.fullName)}
                >
                  <td className="num rank">
                    {item.rank}
                    {/* 좁은 화면에서는 변동 칸을 숨기고 순위 밑에 작게 붙인다. */}
                    <span className="rank-change">{rankChange(item, trend.previousFrom != null)}</span>
                  </td>
                  <td className="num col-opt">{rankChange(item, trend.previousFrom != null)}</td>
                  <td className="repo">
                    {/* 이름이 길어도 하트가 다음 줄로 떨어지지 않게 한 줄로 묶는다. 줄어드는 쪽은 이름이다. */}
                    <span className="repo-line">
                      <a href={item.htmlUrl} target="_blank" rel="noreferrer" onClick={(e) => openDetail(e, item.fullName)}>
                        <RepoName fullName={item.fullName} />
                      </a>
                      <StreakBadge item={streaks.get(item.fullName)} />
                      <span className="repo-actions" onClick={(e) => e.stopPropagation()}>
                        <SaveButton fullName={item.fullName} />
                      </span>
                    </span>
                    {/* AI 요약은 일간 증가량 순위 1~5위에만 만든다. 다른 정렬이나 필터에서는 순위가 달라서 붙이지 않는다. */}
                    {view === 'day' && sort === 'gained' && !language && !newOnly && item.rank <= 5 && aiDay === trend?.to && aiSummaries.has(item.fullName) && (
                      <p className="ai-summary" title={t('ai.note')}>
                        <span className="ai-tag">{t('ai.tag')}</span>
                        {aiSummaries.get(item.fullName)}
                        {/* 폰에는 마우스를 올려 보는 말풍선이 없어서, 행을 펼치면 안내를 글로 보여 준다. */}
                        {expanded === item.fullName && <span className="ai-note">{t('ai.note')}</span>}
                      </p>
                    )}
                  </td>
                  <td className="num col-opt">{numberFormat.format(item.stars)}</td>
                  <td className="num gained">
                    +{numberFormat.format(item.gained)}
                    {item.trackedDays != null && (
                      <span className="tracked-days" title={t('trackedDays.hint')}>
                        {t('trackedDays', { days: item.trackedDays })}
                      </span>
                    )}
                  </td>
                  <td className="num col-opt">{growthRate(item)}</td>
                  <td className="num col-opt">+{numberFormat.format(item.forksGained)}</td>
                  {sort === 'interest' && <td className="num col-opt">{signed(item.watchersGained)}</td>}
                  {sort === 'issues' && <td className="num col-opt">{signed(item.issuesGained)}</td>}
                </tr>
                {expanded === item.fullName && (
                  <tr className="row-more">
                    <td colSpan={9}>
                      <dl className="row-more-list">
                        {trend.previousFrom != null && (
                          <div><dt>{t('col.change')}</dt><dd>{rankChange(item, true)}</dd></div>
                        )}
                        <div><dt>{t('col.stars')}</dt><dd>{numberFormat.format(item.stars)}</dd></div>
                        <div><dt>{t('col.rate')}</dt><dd>{growthRate(item)}</dd></div>
                        <div><dt>{t('col.forks')}</dt><dd>+{numberFormat.format(item.forksGained)}</dd></div>
                        {sort === 'interest' && <div><dt>{t('col.watchers')}</dt><dd>{signed(item.watchersGained)}</dd></div>}
                        {sort === 'issues' && <div><dt>{t('col.issues')}</dt><dd>{signed(item.issuesGained)}</dd></div>}
                      </dl>
                    </td>
                  </tr>
                )}
                </Fragment>
              ))}
            </tbody>
          </table>
        )}
        </div>
        <div className="layout-owners">
          <Owners data={owners} />
        </div>
        </div>
      )}

      {selected && <RepoHistory key={selected} fullName={selected} onClose={() => setSelected(null)} onShowHistory={setSelected} />}

      <footer className="footer">
        {lastCollect ? (
          <span>
            {t('footer.last', { time: formatTime(lastCollect.finishedAt ?? lastCollect.startedAt, locale) })},{' '}
            {lastCollect.status}
            {lastCollect.tracked != null && `, ${t('footer.tracked', { count: numberFormat.format(lastCollect.tracked) })}`}
            {freshness?.dataDate && `, ${t('footer.dataDate', { date: freshness.dataDate })}`}
            {freshness?.stale && (
              <>
                {', '}
                <span className="footer-stale">{t('footer.stale')}</span>
              </>
            )}
          </span>
        ) : (
          <span>{t('footer.none')}</span>
        )}
        {onlineNow != null && (
          <span>
            {t('footer.online', { count: onlineNow.count })}
            {onlineNow.members != null && `, ${t('footer.onlineMembers', { count: onlineNow.members })}`}
          </span>
        )}
        <span className="footer-links">
          <a href={language ? `/feed.xml?language=${encodeURIComponent(language)}` : '/feed.xml'}>
            {language ? `${language} RSS` : 'RSS'}
          </a>
          <a href="https://github.com/Hiyuuna/trendtaker" target="_blank" rel="noreferrer">
            GitHub
          </a>
          <a href="https://apps.apple.com/kr/app/trendtaker/id6844363019?mt=12" target="_blank" rel="noreferrer">
            {t('footer.macApp')}
          </a>
        </span>
      </footer>
    </main>
  )
}

export default App
