import { useEffect, useState } from 'react'
import {
  fetchStatus,
  fetchTrending,
  type StatusResponse,
  type TrendItem,
  type TrendPeriod,
  type TrendResponse,
} from './api'
import './App.css'

const PERIODS: { value: TrendPeriod; label: string; subtitle: string }[] = [
  { value: 'day', label: '일간', subtitle: '하루 동안 별이 많이 늘어난 GitHub 리포' },
  { value: 'week', label: '주간', subtitle: '7일 동안 별이 많이 늘어난 GitHub 리포' },
  { value: 'month', label: '월간', subtitle: '30일 동안 별이 많이 늘어난 GitHub 리포' },
]

const numberFormat = new Intl.NumberFormat('ko-KR')

function formatTime(value: string) {
  return new Date(value).toLocaleString('ko-KR', { dateStyle: 'medium', timeStyle: 'short' })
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
  const [period, setPeriod] = useState<TrendPeriod>('day')
  const [trend, setTrend] = useState<TrendResponse | null>(null)
  const [loadedPeriod, setLoadedPeriod] = useState<TrendPeriod | null>(null)
  const [status, setStatus] = useState<StatusResponse | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    fetchStatus()
      .then(setStatus)
      .catch(() => setStatus(null))
  }, [])

  useEffect(() => {
    let cancelled = false
    fetchTrending(period)
      .then((result) => {
        if (cancelled) return
        setTrend(result)
        setLoadedPeriod(period)
        setError(null)
      })
      .catch((e: Error) => {
        if (!cancelled) setError(e.message)
      })
    return () => {
      cancelled = true
    }
  }, [period])

  const current = PERIODS.find((p) => p.value === period) ?? PERIODS[0]
  const loading = !error && loadedPeriod !== period

  const lastCollect = status?.lastCollect

  return (
    <main className="page">
      <header className="header">
        <h1>trendtaker</h1>
        <p className="subtitle">{current.subtitle}</p>
        {trend?.from && trend.to && (
          <p className="period">
            {trend.from} → {trend.to}
          </p>
        )}
      </header>

      <nav className="tabs" aria-label="기간">
        {PERIODS.map((p) => (
          <button
            key={p.value}
            type="button"
            className={p.value === period ? 'tab active' : 'tab'}
            aria-pressed={p.value === period}
            onClick={() => setPeriod(p.value)}
          >
            {p.label}
          </button>
        ))}
      </nav>

      {error && <p className="message">불러오지 못했습니다 ({error})</p>}
      {loading && <p className="message">불러오는 중</p>}
      {!loading && trend && trend.items.length === 0 && (
        <p className="message">아직 비교할 수집 기록이 없습니다</p>
      )}

      {!loading && trend && trend.items.length > 0 && (
        <table className="table">
          <thead>
            <tr>
              <th className="num">#</th>
              <th className="num">변동</th>
              <th>리포</th>
              <th className="num">별</th>
              <th className="num">증가</th>
              <th className="num">증가율</th>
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
                </td>
                <td className="num">{numberFormat.format(item.stars)}</td>
                <td className="num gained">+{numberFormat.format(item.gained)}</td>
                <td className="num">{growthRate(item)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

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
        <a href="https://github.com/Hiyuuna/trendtaker" target="_blank" rel="noreferrer">
          GitHub
        </a>
      </footer>
    </main>
  )
}

export default App
