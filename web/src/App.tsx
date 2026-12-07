import { useEffect, useState } from 'react'
import {
  fetchLanguages,
  fetchRising,
  fetchStatus,
  fetchTrending,
  type LanguageCount,
  type RisingResponse,
  type StatusResponse,
  type TrendItem,
  type TrendPeriod,
  type TrendResponse,
  type TrendSort,
} from './api'
import RepoHistory from './RepoHistory'
import Search from './Search'
import Topics from './Topics'
import './App.css'

type View = TrendPeriod | 'rising' | 'topics' | 'search'

const VIEWS: { value: View; label: string; subtitle: string }[] = [
  { value: 'day', label: '일간', subtitle: '하루 동안 별이 많이 늘어난 GitHub 리포' },
  { value: 'week', label: '주간', subtitle: '7일 동안 별이 많이 늘어난 GitHub 리포' },
  { value: 'month', label: '월간', subtitle: '30일 동안 별이 많이 늘어난 GitHub 리포' },
  { value: 'rising', label: '급상승', subtitle: '평소보다 3배 이상 빠르게 별이 늘어난 GitHub 리포' },
  { value: 'topics', label: '트렌딩 분야', subtitle: '이번 주 상위 100개 리포 중 토픽을 2개 이상 공유하는 리포 묶음' },
  { value: 'search', label: '검색', subtitle: '수집한 GitHub 리포를 Lucene으로 검색' },
]

const SORTS: { value: TrendSort; label: string }[] = [
  { value: 'gained', label: '증가량' },
  { value: 'hot', label: '지금 뜨는' },
  { value: 'interest', label: '관심도' },
  { value: 'rate', label: '증가율' },
  { value: 'forks', label: '포크 증가' },
  { value: 'issues', label: '이슈 증가' },
]

const numberFormat = new Intl.NumberFormat('ko-KR')

function formatTime(value: string) {
  return new Date(value).toLocaleString('ko-KR', { dateStyle: 'medium', timeStyle: 'short' })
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

function rankChange(item: TrendItem, compared: boolean) {
  if (!compared) return null
  if (item.previousRank == null) return <span className="change new">NEW</span>
  const diff = item.previousRank - item.rank
  if (diff > 0) return <span className="change up">▲{diff}</span>
  if (diff < 0) return <span className="change down">▼{-diff}</span>
  return <span className="change same">–</span>
}

function App() {
  const [view, setView] = useState<View>('day')
  const [selected, setSelected] = useState<string | null>(null)
  const [chosenSort, setSort] = useState<TrendSort>('gained')
  const [language, setLanguage] = useState('')
  const [languages, setLanguages] = useState<LanguageCount[]>([])
  const sort: TrendSort = view === 'day' && chosenSort === 'hot' ? 'gained' : chosenSort
  const sorts = SORTS.filter((o) => o.value !== 'hot' || view !== 'day')
  const [trend, setTrend] = useState<TrendResponse | null>(null)
  const [rising, setRising] = useState<RisingResponse | null>(null)
  const [loaded, setLoaded] = useState<string | null>(null)
  const [status, setStatus] = useState<StatusResponse | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    fetchStatus()
      .then(setStatus)
      .catch(() => setStatus(null))
    fetchLanguages()
      .then(setLanguages)
      .catch(() => setLanguages([]))
  }, [])

  useEffect(() => {
    if (view === 'search' || view === 'topics') return
    let cancelled = false
    const key = `${view}:${sort}:${language}`
    const load =
      view === 'rising'
        ? fetchRising().then((result) => {
            if (!cancelled) setRising(result)
          })
        : fetchTrending(view, sort, language).then((result) => {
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
  }, [view, sort, language])

  const current = VIEWS.find((v) => v.value === view) ?? VIEWS[0]
  const standalone = view === 'search' || view === 'topics'
  const loading = !standalone && !error && loaded !== `${view}:${sort}:${language}`
  const shown = view === 'rising' ? rising : standalone ? null : trend

  const lastCollect = status?.lastCollect

  return (
    <main className={view === 'search' ? 'page wide' : 'page'}>
      <header className="header">
        <h1>
          <img src="/favicon.svg" alt="" className="logo" />
          trendtaker
        </h1>
        <p className="subtitle">{current.subtitle}</p>
        {!loading && shown?.from && shown.to && (
          <p className="period">
            {shown.from} → {shown.to}
          </p>
        )}
        {!loading && view !== 'rising' && !standalone && sort === 'interest' && trend?.watcherWeight != null && trend.watcherWeight > 0 && (
          <p className="period">Watch 1명을 별 {trend.watcherWeight.toFixed(1)}개로 계산</p>
        )}
      </header>

      <nav className="tabs" aria-label="기간">
        {VIEWS.map((v) => (
          <button
            key={v.value}
            type="button"
            className={v.value === view ? 'tab active' : 'tab'}
            aria-pressed={v.value === view}
            onClick={() => setView(v.value)}
          >
            {v.label}
          </button>
        ))}
      </nav>

      {view !== 'rising' && !standalone && (
        <nav className="sorts" aria-label="정렬">
          {sorts.map((o) => (
            <button
              key={o.value}
              type="button"
              className={o.value === sort ? 'sort active' : 'sort'}
              aria-pressed={o.value === sort}
              onClick={() => setSort(o.value)}
            >
              {o.label}
            </button>
          ))}
          {languages.length > 0 && (
            <select
              className="language"
              aria-label="언어"
              value={language}
              onChange={(e) => setLanguage(e.target.value)}
            >
              <option value="">모든 언어</option>
              {languages.map((l) => (
                <option key={l.language} value={l.language}>
                  {l.language}
                </option>
              ))}
            </select>
          )}
        </nav>
      )}

      {view === 'search' && <Search onShowHistory={setSelected} />}

      {view === 'topics' && <Topics onShowHistory={setSelected} />}

      {!standalone && (
        <>
        {error && <p className="message">불러오지 못했습니다 ({error})</p>}
        {loading && <p className="message">불러오는 중</p>}
        {!loading && shown && shown.items.length === 0 && (
          <p className="message">
            {view === 'rising'
              ? '지금은 급상승한 리포가 없습니다'
              : language
                ? `${language} 리포 중 순위에 오른 리포가 없습니다`
                : '아직 비교할 수집 기록이 없습니다'}
          </p>
        )}

        {!loading && view === 'rising' && rising && rising.items.length > 0 && (
          <table className="table">
            <thead>
              <tr>
                <th className="num">#</th>
                <th>리포</th>
                <th className="num">별</th>
                <th className="num">증가</th>
                <th className="num">평소 하루</th>
                <th className="num">배수</th>
              </tr>
            </thead>
            <tbody>
              {rising.items.map((item) => (
                <tr key={item.fullName}>
                  <td className="num rank">{item.rank}</td>
                  <td className="repo">
                    <a href={item.htmlUrl} target="_blank" rel="noreferrer">
                      {item.fullName}
                    </a>
                    <button type="button" className="history-btn" onClick={() => setSelected(item.fullName)}>
                      상세
                    </button>
                  </td>
                  <td className="num">{numberFormat.format(item.stars)}</td>
                  <td className="num gained">+{numberFormat.format(item.gained)}</td>
                  <td className="num">{numberFormat.format(item.usualDaily)}</td>
                  <td className="num ratio">×{item.ratio.toFixed(1)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}

        {!loading && view !== 'rising' && trend && trend.items.length > 0 && (
          <table className="table">
            <thead>
              <tr>
                <th className="num">#</th>
                <th className="num">변동</th>
                <th>리포</th>
                <th className="num">별</th>
                <th className="num">증가</th>
                <th className="num">증가율</th>
                <th className="num">포크 증가</th>
                {sort === 'interest' && <th className="num">Watch 증가</th>}
                {sort === 'issues' && <th className="num">이슈 증가</th>}
              </tr>
            </thead>
            <tbody>
              {trend.items.map((item) => (
                <tr key={item.fullName}>
                  <td className="num rank">{item.rank}</td>
                  <td className="num">{rankChange(item, trend.previousFrom != null)}</td>
                  <td className="repo">
                    <a href={item.htmlUrl} target="_blank" rel="noreferrer">
                      {item.fullName}
                    </a>
                    <button type="button" className="history-btn" onClick={() => setSelected(item.fullName)}>
                      상세
                    </button>
                  </td>
                  <td className="num">{numberFormat.format(item.stars)}</td>
                  <td className="num gained">+{numberFormat.format(item.gained)}</td>
                  <td className="num">{growthRate(item)}</td>
                  <td className="num">+{numberFormat.format(item.forksGained)}</td>
                  {sort === 'interest' && <td className="num">{signed(item.watchersGained)}</td>}
                  {sort === 'issues' && <td className="num">{signed(item.issuesGained)}</td>}
                </tr>
              ))}
            </tbody>
          </table>
        )}
        </>
      )}

      {selected && <RepoHistory fullName={selected} onClose={() => setSelected(null)} />}

      <footer className="footer">
        {lastCollect ? (
          <span>
            마지막 수집 {formatTime(lastCollect.finishedAt ?? lastCollect.startedAt)} ·{' '}
            {lastCollect.status}
            {lastCollect.tracked != null && ` · 추적 ${numberFormat.format(lastCollect.tracked)}개`}
          </span>
        ) : (
          <span>수집 기록 없음</span>
        )}
        <span className="footer-links">
          <a href={language ? `/feed.xml?language=${encodeURIComponent(language)}` : '/feed.xml'}>
            {language ? `${language} RSS` : 'RSS'}
          </a>
          <a href="https://github.com/Hiyuuna/trendtaker" target="_blank" rel="noreferrer">
            GitHub
          </a>
        </span>
      </footer>
    </main>
  )
}

export default App
