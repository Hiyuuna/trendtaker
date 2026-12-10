import { useEffect, useState } from 'react'
import { fetchDetail, type HistoryPoint, type RepoDetail, type Standing } from './api'
import { useT, type Key } from './i18n'
import SaveButton from './SaveButton'

const W = 640
const H = 240
const PAD = { top: 16, right: 16, bottom: 28, left: 56 }

const numberFormat = new Intl.NumberFormat('ko-KR')

function Chart({ fullName, points }: { fullName: string; points: HistoryPoint[] }) {
  const { t } = useT()
  if (points.length < 2) {
    return <p className="message">{t('chart.notEnough')}</p>
  }
  const stars = points.map((p) => p.stars)
  const min = Math.min(...stars)
  const max = Math.max(...stars)
  const span = max - min || 1
  const innerW = W - PAD.left - PAD.right
  const innerH = H - PAD.top - PAD.bottom
  // 가로 위치는 순번이 아니라 날짜로 정해서, 수집이 빠진 날도 실제 간격대로 그린다.
  const first = Date.parse(points[0].date)
  const days = (Date.parse(points[points.length - 1].date) - first) || 1
  const x = (date: string) => PAD.left + (innerW * (Date.parse(date) - first)) / days
  const y = (v: number) => PAD.top + innerH - (innerH * (v - min)) / span
  const line = points.map((p, i) => `${i === 0 ? 'M' : 'L'}${x(p.date).toFixed(1)},${y(p.stars).toFixed(1)}`).join(' ')
  const gained = points[points.length - 1].stars - points[0].stars

  return (
    <>
      <p className="history-summary">
        {points[0].date} → {points[points.length - 1].date} · {t('chart.days', { days: points.length })}{' '}
        <span className="gained">+{numberFormat.format(gained)}</span>
      </p>
      <svg className="history-chart" viewBox={`0 0 ${W} ${H}`} role="img" aria-label={t('chart.aria', { name: fullName })}>
        <line x1={PAD.left} y1={PAD.top + innerH} x2={W - PAD.right} y2={PAD.top + innerH} className="axis" />
        <text x={PAD.left - 8} y={y(max) + 4} textAnchor="end" className="tick">
          {numberFormat.format(max)}
        </text>
        <text x={PAD.left - 8} y={y(min) + 4} textAnchor="end" className="tick">
          {numberFormat.format(min)}
        </text>
        <text x={x(points[0].date)} y={H - 8} textAnchor="start" className="tick">
          {points[0].date}
        </text>
        <text x={x(points[points.length - 1].date)} y={H - 8} textAnchor="end" className="tick">
          {points[points.length - 1].date}
        </text>
        <path d={line} className="line" />
        {points.map((p) => (
          <circle key={p.date} cx={x(p.date)} cy={y(p.stars)} r={3} className="dot">
            <title>
              {t('chart.point', { date: p.date, stars: numberFormat.format(p.stars), forks: numberFormat.format(p.forks) })}
            </title>
          </circle>
        ))}
      </svg>
    </>
  )
}

function StandingCell({ label, standing }: { label: Key; standing: Standing }) {
  const { t } = useT()
  return (
    <div className="detail-standing">
      <span className="detail-label">{t(label)}</span>
      <strong>{standing.rank ? t('rank', { rank: standing.rank }) : t('rank.out')}</strong>
      {standing.gained !== null && (
        <span className="gained">
          {standing.gained >= 0 ? '+' : ''}
          {numberFormat.format(standing.gained)}
        </span>
      )}
    </div>
  )
}

function RankHistory({ detail }: { detail: RepoDetail }) {
  const { t } = useT()
  if (detail.ranks.length === 0) return null
  return (
    <section className="detail-ranks">
      <p className="history-summary">
        {t('ranks.summary', { days: detail.ranks.length, ranked: detail.rankedDays })}
        {detail.bestRank && ` · ${t('ranks.best', { rank: detail.bestRank })}`}
      </p>
      <ol className="rank-days">
        {detail.ranks.map((r) => (
          <li key={r.date} className={r.rank ? 'ranked' : undefined} title={r.date}>
            <span className="rank-date">{r.date.slice(5)}</span>
            <span>{r.rank ? t('rank', { rank: r.rank }) : '-'}</span>
          </li>
        ))}
      </ol>
    </section>
  )
}

function Related({ detail, onShowHistory }: { detail: RepoDetail; onShowHistory: (fullName: string) => void }) {
  const { t } = useT()
  if (!detail.relatedGroup || detail.related.length === 0) return null
  return (
    <section className="detail-related">
      <p className="history-summary">{t('related.title', { group: detail.relatedGroup })}</p>
      <ul className="topic-repos">
        {detail.related.map((repo) => (
          <li key={repo.fullName}>
            <span className="card-rank">{repo.rank}</span>
            <a href={repo.htmlUrl} target="_blank" rel="noreferrer">
              {repo.fullName}
            </a>
            <button type="button" className="history-btn" onClick={() => onShowHistory(repo.fullName)}>
              {t('detail')}
            </button>
          </li>
        ))}
      </ul>
    </section>
  )
}

function RepoHistory({
  fullName,
  onClose,
  onShowHistory,
}: {
  fullName: string
  onClose: () => void
  onShowHistory: (fullName: string) => void
}) {
  const { t } = useT()
  const [detail, setDetail] = useState<RepoDetail | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    fetchDetail(fullName)
      .then((result) => {
        if (!cancelled) setDetail(result)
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
      <section className="history" role="dialog" aria-label={t('detail.aria', { name: fullName })} onClick={(e) => e.stopPropagation()}>
        <header className="history-head">
          <a href={`https://github.com/${fullName}`} target="_blank" rel="noreferrer" className="card-name">
            {fullName}
          </a>
          {detail?.stars !== null && detail?.stars !== undefined && (
            <span className="card-stars">★ {numberFormat.format(detail.stars)}</span>
          )}
          <SaveButton fullName={fullName} />
          <button type="button" className="close" aria-label={t('close')} onClick={onClose}>
            ×
          </button>
        </header>
        {detail?.description && <p className="card-desc history-desc">{detail.description}</p>}
        {detail && (detail.language || detail.topics.length > 0) && (
          <div className="card-meta detail-meta">
            {detail.language && <span className="tag lang">{detail.language}</span>}
            {detail.topics.map((t) => (
              <span key={t} className="tag">
                {t}
              </span>
            ))}
          </div>
        )}
        {error && <p className="message">{t('loadFailed', { error })}</p>}
        {!error && !detail && <p className="message">{t('loading')}</p>}
        {detail && (
          <>
            <div className="detail-standings">
              <StandingCell label="standing.day" standing={detail.day} />
              <StandingCell label="standing.week" standing={detail.week} />
              <StandingCell label="standing.month" standing={detail.month} />
            </div>
            <Chart fullName={detail.fullName} points={detail.points} />
            <RankHistory detail={detail} />
            <Related detail={detail} onShowHistory={onShowHistory} />
          </>
        )}
      </section>
    </div>
  )
}

export default RepoHistory
