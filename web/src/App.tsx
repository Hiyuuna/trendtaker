import { useEffect, useState } from 'react'
import {
  fetchStatus,
  fetchTrending,
  type StatusResponse,
  type TrendItem,
  type TrendResponse,
} from './api'
import './App.css'

const numberFormat = new Intl.NumberFormat('ko-KR')

function formatTime(value: string) {
  return new Date(value).toLocaleString('ko-KR', { dateStyle: 'medium', timeStyle: 'short' })
}

function growthRate(item: TrendItem) {
  const before = item.stars - item.gained
  if (before <= 0) return '-'
  return `${((item.gained / before) * 100).toFixed(1)}%`
}

function App() {
  const [trend, setTrend] = useState<TrendResponse | null>(null)
  const [status, setStatus] = useState<StatusResponse | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    fetchTrending()
      .then(setTrend)
      .catch((e: Error) => setError(e.message))
    fetchStatus()
      .then(setStatus)
      .catch(() => setStatus(null))
  }, [])

  const lastCollect = status?.lastCollect

  return (
    <main className="page">
      <header className="header">
        <h1>trendtaker</h1>
        <p className="subtitle">하루 동안 별이 많이 늘어난 GitHub 리포</p>
        {trend?.from && trend.to && (
          <p className="period">
            {trend.from} → {trend.to}
          </p>
        )}
      </header>

      {error && <p className="message">불러오지 못했습니다 ({error})</p>}
      {!error && !trend && <p className="message">불러오는 중</p>}
      {trend && trend.items.length === 0 && (
        <p className="message">아직 비교할 수집 기록이 없습니다</p>
      )}

      {trend && trend.items.length > 0 && (
        <table className="table">
          <thead>
            <tr>
              <th className="num">#</th>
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
