import { useEffect, useState } from 'react'
import { fetchHistory, type RepoHistory as History } from './api'

const W = 640
const H = 240
const PAD = { top: 16, right: 16, bottom: 28, left: 56 }

const numberFormat = new Intl.NumberFormat('ko-KR')

function Chart({ history }: { history: History }) {
  const points = history.points
  if (points.length < 2) {
    return <p className="message">아직 그래프를 그릴 만큼 수집된 날이 없습니다</p>
  }
  const stars = points.map((p) => p.stars)
  const min = Math.min(...stars)
  const max = Math.max(...stars)
  const span = max - min || 1
  const innerW = W - PAD.left - PAD.right
  const innerH = H - PAD.top - PAD.bottom
  const x = (i: number) => PAD.left + (innerW * i) / (points.length - 1)
  const y = (v: number) => PAD.top + innerH - (innerH * (v - min)) / span
  const line = points.map((p, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(p.stars).toFixed(1)}`).join(' ')
  const gained = points[points.length - 1].stars - points[0].stars

  return (
    <>
      <p className="history-summary">
        {points[0].date} → {points[points.length - 1].date} · {points.length}일 수집 · 별{' '}
        <span className="gained">+{numberFormat.format(gained)}</span>
      </p>
      <svg className="history-chart" viewBox={`0 0 ${W} ${H}`} role="img" aria-label={`${history.fullName} 날짜별 별 개수`}>
        <line x1={PAD.left} y1={PAD.top + innerH} x2={W - PAD.right} y2={PAD.top + innerH} className="axis" />
        <text x={PAD.left - 8} y={y(max) + 4} textAnchor="end" className="tick">
          {numberFormat.format(max)}
        </text>
        <text x={PAD.left - 8} y={y(min) + 4} textAnchor="end" className="tick">
          {numberFormat.format(min)}
        </text>
        <text x={x(0)} y={H - 8} textAnchor="start" className="tick">
          {points[0].date}
        </text>
        <text x={x(points.length - 1)} y={H - 8} textAnchor="end" className="tick">
          {points[points.length - 1].date}
        </text>
        <path d={line} className="line" />
        {points.map((p, i) => (
          <circle key={p.date} cx={x(i)} cy={y(p.stars)} r={3} className="dot">
            <title>
              {p.date} · 별 {numberFormat.format(p.stars)} · 포크 {numberFormat.format(p.forks)}
            </title>
          </circle>
        ))}
      </svg>
    </>
  )
}

function RepoHistory({ fullName, onClose }: { fullName: string; onClose: () => void }) {
  const [history, setHistory] = useState<History | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    fetchHistory(fullName)
      .then((result) => {
        if (!cancelled) setHistory(result)
      })
      .catch((e: Error) => {
        if (!cancelled) setError(e.message)
      })
    return () => {
      cancelled = true
    }
  }, [fullName])

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onClose])

  return (
    <div className="overlay" onClick={onClose}>
      <section className="history" role="dialog" aria-label={`${fullName} 별 추이`} onClick={(e) => e.stopPropagation()}>
        <header className="history-head">
          <a href={`https://github.com/${fullName}`} target="_blank" rel="noreferrer" className="card-name">
            {fullName}
          </a>
          <button type="button" className="close" aria-label="닫기" onClick={onClose}>
            ×
          </button>
        </header>
        {history?.description && <p className="card-desc history-desc">{history.description}</p>}
        {error && <p className="message">불러오지 못했습니다 ({error})</p>}
        {!error && !history && <p className="message">불러오는 중</p>}
        {history && <Chart history={history} />}
      </section>
    </div>
  )
}

export default RepoHistory
