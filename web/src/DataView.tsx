import { useEffect, useState } from 'react'
import {
  fetchDays,
  fetchLanguages,
  fetchRuns,
  fetchUntracked,
  type DayCount,
  type LanguageCount,
  type RunSummary,
  type UntrackedReason,
  type UntrackedResponse,
} from './api'
import { useT, type Key } from './i18n'

// 수집 현황(data) 화면. 추적 리포 추이, 언어 비율, 실행마다의 신규(잔디 칸)와 소요 시간(타임라인), 날짜별 기록을 보여 준다.

const PALETTE = [
  '#f783ac', '#b197fc', '#74c0fc', '#63e6be', '#ffd8a8', '#e599f7', '#91a7ff', '#66d9e8', '#8ce99a',
  '#ffc9c9', '#d0bfff', '#a5d8ff', '#96f2d7', '#ffe066', '#fcc2d7', '#bac8ff', '#c3fae8',
]
const NO_LANGUAGE_COLOR = '#3a414b'
const ALL_LANGUAGES = 50

function languageColor(index: number) {
  if (index < PALETTE.length) return PALETTE[index]
  // 팔레트를 넘으면 색상만 돌려 가며 연한 색을 만든다.
  return `hsl(${(index * 137.5) % 360} 70% 78%)`
}

// '2026-12-12' -> '12.12'
function shortDay(day: string) {
  return day.slice(5).replace('-', '.')
}

// 서버 시각을 한국 날짜로 바꿔 '12.12'처럼 보여 준다.
function runDay(startedAt: string) {
  const parts = new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', month: '2-digit', day: '2-digit' })
    .formatToParts(new Date(startedAt))
  const month = parts.find((p) => p.type === 'month')?.value ?? ''
  const day = parts.find((p) => p.type === 'day')?.value ?? ''
  return `${month}.${day}`
}

// 서버 시각을 한국 시간의 하루 중 분(0~1439)으로 바꾼다.
function kstMinutes(iso: string) {
  const parts = new Intl.DateTimeFormat('en-GB', { timeZone: 'Asia/Seoul', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
    .formatToParts(new Date(iso))
  const hour = Number(parts.find((p) => p.type === 'hour')?.value ?? 0)
  const minute = Number(parts.find((p) => p.type === 'minute')?.value ?? 0)
  return hour * 60 + minute + new Date(iso).getSeconds() / 60
}

function clock(minutes: number) {
  const m = Math.round(minutes)
  return `${Math.floor(m / 60) % 24}:${String(m % 60).padStart(2, '0')}`
}

// 실행마다 새로 찾은 리포 수를 잔디 칸으로. 많을수록 진하다. 칸을 누르거나 올리면 날짜와 개수가 작게 뜬다.
function DiscoveredGrass({ runs }: { runs: RunSummary[] }) {
  const { t } = useT()
  const [picked, setPicked] = useState(runs.length - 1)
  const values = runs.map((r) => r.discovered ?? 0)
  const low = Math.min(...values)
  const high = Math.max(...values)
  const level = (v: number) => (high === low ? 1 : 0.18 + (0.82 * (v - low)) / (high - low))
  const current = runs[Math.min(picked, runs.length - 1)]
  return (
    <div className="data-grass">
      {runs.map((r, i) => (
        <button
          key={r.startedAt}
          type="button"
          className={i === picked ? 'data-cell picked' : 'data-cell'}
          style={{ opacity: level(values[i]) }}
          aria-label={`${runDay(r.startedAt)} ${values[i]}`}
          onClick={() => setPicked(i)}
          onMouseEnter={() => setPicked(i)}
          onFocus={() => setPicked(i)}
        />
      ))}
      <span className="data-tip" style={{ left: `${((picked + 0.5) / runs.length) * 100}%` }}>
        {runDay(current.startedAt)} {t('data.new')} {current.discovered ?? 0}
        {t('data.unit')}
      </span>
    </div>
  )
}

// 실행마다 몇 시에 시작해서 언제 끝났는지 가로 줄로 보여 준다. 위가 오래된 실행, 맨 아래가 최근 실행이다.
function DurationTimeline({ runs }: { runs: RunSummary[] }) {
  const W = 260
  const row = 6
  const H = runs.length * row
  const spans = runs.map((r) => {
    const start = kstMinutes(r.startedAt)
    return { start, end: start + (r.durationSeconds ?? 0) / 60, day: runDay(r.startedAt) }
  })
  const from = Math.floor(Math.min(...spans.map((s) => s.start)) / 5) * 5
  const to = Math.max(from + 5, Math.ceil(Math.max(...spans.map((s) => s.end)) / 5) * 5)
  const step = [5, 10, 15, 30, 60, 120].find((m) => (to - from) / m <= 4) ?? 240
  const ticks: number[] = []
  for (let m = Math.ceil(from / step) * step; m <= to; m += step) ticks.push(m)
  const edge = 16
  const x = (m: number) => edge + ((m - from) / (to - from)) * (W - 2 * edge)
  const lastIndex = spans.length - 1
  return (
    <svg className="data-mini" viewBox={`0 0 ${W} ${H + 16}`} role="img" aria-label={`${clock(from)} ~ ${clock(to)}`}>
      {ticks.map((m) => (
        <g key={m}>
          <line className="data-grid" x1={x(m)} x2={x(m)} y1="0" y2={H} strokeDasharray="2 3" />
          <text className="data-axis" x={x(m)} y={H + 12} textAnchor="middle">
            {clock(m)}
          </text>
        </g>
      ))}
      {spans.map((s, i) => (
        <rect
          key={i}
          className={i === lastIndex ? 'data-span last' : 'data-span'}
          x={x(s.start)}
          y={i * row + 1}
          width={Math.max(x(s.end) - x(s.start), 2)}
          height={row - 2}
          rx="2"
        >
          <title>{`${s.day} ${clock(s.start)} ~ ${clock(s.end)}`}</title>
        </rect>
      ))}
    </svg>
  )
}

function TrackedChart({ days }: { days: DayCount[] }) {
  const W = 560
  const H = 370
  const pad = 8
  const max = Math.max(...days.map((d) => d.count)) * 1.05
  const x = (i: number) => (days.length === 1 ? W / 2 : pad + (i * (W - 2 * pad)) / (days.length - 1))
  const y = (v: number) => H - 18 - (v / max) * (H - 34)
  const last = days[days.length - 1]
  const lastIndex = days.length - 1
  return (
    <svg className="data-chart" viewBox={`0 0 ${W} ${H}`} role="img" aria-label={`${days[0].day} ~ ${last.day}`}>
      {[0, 0.5, 1].map((r) => (
        <line key={r} className="data-grid" x1="0" x2={W} y1={y(max * r)} y2={y(max * r)} strokeDasharray={r ? '2 4' : undefined} />
      ))}
      <polyline className="data-line" points={days.map((d, i) => `${x(i)},${y(d.count)}`).join(' ')} />
      {days.map((d, i) => (
        <circle key={d.day} className={i === lastIndex ? 'data-dot last' : 'data-dot'} cx={x(i)} cy={y(d.count)} r={i === lastIndex ? 4 : 2.4}>
          <title>{`${d.day} ${d.count}`}</title>
        </circle>
      ))}
      <text className="data-label" x={x(lastIndex)} y={y(last.count) - 10} textAnchor="end">
        {last.count}
      </text>
      <text className="data-axis" x={x(0)} y={H - 2}>
        {shortDay(days[0].day)}
      </text>
      {days.length > 1 && (
        <text className="data-axis" x={x(lastIndex)} y={H - 2} textAnchor="end">
          {shortDay(last.day)}
        </text>
      )}
    </svg>
  )
}

function LanguageDonut({ slices, total }: { slices: { name: string; count: number; color: string }[]; total: number }) {
  const { t } = useT()
  const r = 58
  const c = 2 * Math.PI * r
  // 조각마다 시작 위치를 미리 계산해 둔다.
  const arcs = slices.map((s, i) => {
    const before = slices.slice(0, i).reduce((sum, p) => sum + p.count, 0)
    return { ...s, length: (c * s.count) / total, offset: (c * before) / total }
  })
  const languageCount = slices.filter((s) => s.color !== NO_LANGUAGE_COLOR).length
  return (
    <div className="data-donut">
      <svg viewBox="0 0 150 150" role="img" aria-label={t('data.languages')}>
        {arcs.map((s) => (
          <circle
            key={s.name}
            r={r}
            cx="75"
            cy="75"
            fill="none"
            stroke={s.color}
            strokeWidth="18"
            strokeDasharray={`${Math.max(s.length - 1.5, 0.5)} ${c}`}
            strokeDashoffset={-s.offset}
            transform="rotate(-90 75 75)"
          >
            <title>{`${s.name} ${s.count}`}</title>
          </circle>
        ))}
        <text className="data-donut-num" x="75" y="77" textAnchor="middle">
          {languageCount}
        </text>
        <text className="data-donut-sub" x="75" y="91" textAnchor="middle">
          {t('data.languageCount')}
        </text>
      </svg>
      <div className="data-legend">
        {slices.map((s) => (
          <div key={s.name}>
            <i style={{ background: s.color }} />
            {s.name}
            <b>{((s.count / total) * 100).toFixed(1)}%</b>
          </div>
        ))}
      </div>
    </div>
  )
}

const REASON_COLORS: Record<UntrackedReason, string> = { QUIET: '#b197fc', FAILED: '#f783ac', RATE_LIMITED: '#ffc078', NEW: '#74c0fc' }
const REASON_TEXT: Record<UntrackedReason, [Key, Key]> = {
  QUIET: ['data.reason.QUIET', 'data.reason.QUIET.note'],
  FAILED: ['data.reason.FAILED', 'data.reason.FAILED.note'],
  RATE_LIMITED: ['data.reason.RATE_LIMITED', 'data.reason.RATE_LIMITED.note'],
  NEW: ['data.reason.NEW', 'data.reason.NEW.note'],
}

// 마지막 수집에서 빠진 리포를 이유별 비율로. 한 줄 막대를 이유 색으로 나누고, 아래에 개수와 설명을 붙인다.
// GitHub에서 사라진 리포는 그날 빠진 게 아니라 쌓인 수라서 넣지 않는다.
function UntrackedReasons({ data }: { data: UntrackedResponse }) {
  const { t, locale } = useT()
  const number = new Intl.NumberFormat(locale)
  const missing = data.reasons.reduce((sum, r) => sum + r.count, 0)
  if (!data.day) return null
  if (missing === 0) {
    return (
      <div className="data-untracked">
        <div className="data-label-text">
          {t('data.untracked')}
          <span>{t('data.untrackedNone', { day: shortDay(data.day) })}</span>
        </div>
      </div>
    )
  }
  const shown = data.reasons.filter((r) => r.count > 0)
  return (
    <div className="data-untracked">
      <div className="data-label-text">
        {t('data.untracked')}
        <span>{t('data.untrackedNote', { day: shortDay(data.day), count: number.format(missing) })}</span>
      </div>
      <div className="data-split" role="img" aria-label={t('data.untracked')}>
        {shown.map((r) => (
          <i key={r.reason} style={{ flexGrow: r.count, background: REASON_COLORS[r.reason] }} />
        ))}
      </div>
      <div className="data-reasons">
        {shown.map((r) => (
          <div key={r.reason}>
            <em style={{ background: REASON_COLORS[r.reason] }} />
            <span>
              {t(REASON_TEXT[r.reason][0])}
              <small>{t(REASON_TEXT[r.reason][1])}</small>
            </span>
            <b>
              {((r.count / missing) * 100).toFixed(0)}%<small>{number.format(r.count)}</small>
            </b>
          </div>
        ))}
      </div>
    </div>
  )
}

export default function DataView() {
  const { t, locale } = useT()
  const [days, setDays] = useState<DayCount[] | null>(null)
  const [runs, setRuns] = useState<RunSummary[] | null>(null)
  const [languages, setLanguages] = useState<LanguageCount[]>([])
  const [untracked, setUntracked] = useState<UntrackedResponse | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    Promise.all([fetchDays(), fetchRuns()])
      .then(([d, r]) => {
        if (cancelled) return
        setDays(d)
        setRuns(r)
      })
      .catch((e: Error) => {
        if (!cancelled) setError(e.message)
      })
    // 빠진 이유와 언어 비율은 보조 정보라, 못 불러오면 그 칸만 비운다.
    fetchUntracked()
      .then((result) => {
        if (!cancelled) setUntracked(result)
      })
      .catch(() => {})
    fetchLanguages(ALL_LANGUAGES)
      .then((result) => {
        if (!cancelled) setLanguages(result)
      })
      .catch(() => {})
    return () => {
      cancelled = true
    }
  }, [])

  const number = new Intl.NumberFormat(locale)
  const duration = (seconds: number | null) => {
    if (seconds == null) return '-'
    const m = Math.floor(seconds / 60)
    const s = seconds % 60
    return m > 0 ? t('data.minSec', { m, s }) : t('data.sec', { s })
  }

  if (error) return <p className="message">{t('loadFailed', { error })}</p>
  if (!days || !runs) return null
  if (days.length === 0 && runs.length === 0) return <p className="message">{t('data.empty')}</p>

  const latestDay = days[days.length - 1]
  const previousDay = days.length > 1 ? days[days.length - 2] : null
  const delta = latestDay && previousDay ? latestDay.count - previousDay.count : null

  // 최근 실행이 앞에 오므로, 차트는 오래된 것부터 그리게 뒤집는다. 끝나지 않은 실행은 뺀다.
  const finished = runs.filter((r) => r.finishedAt != null)
  const oldestFirst = [...finished].reverse()
  const latestRun = finished[0] ?? null

  const languageTotal = languages.reduce((sum, l) => sum + l.count, 0)
  const total = Math.max(latestDay?.count ?? 0, languageTotal)
  const slices = languages.map((l, i) => ({ name: l.language, count: l.count, color: languageColor(i) }))
  if (total > languageTotal) slices.push({ name: t('data.noLanguage'), count: total - languageTotal, color: NO_LANGUAGE_COLOR })

  return (
    <section className="data-view">
      <div className="data-top">
        {latestDay && (
          <div>
            <div className="data-label-text">{t('data.tracked')}</div>
            <div className="data-big">
              <span className="data-num">
                {number.format(latestDay.count)}
                <span className="data-unit">{t('data.unit')}</span>
              </span>
              {delta != null && (
                <span className="data-delta">
                  {delta >= 0 ? '+' : ''}
                  {number.format(delta)}
                  <span>{t('data.prevDay')}</span>
                </span>
              )}
            </div>
            <TrackedChart days={days} />
          </div>
        )}
        {slices.length > 0 && total > 0 && (
          <div>
            <div className="data-label-text">
              {t('data.languages')}
              <span>{t('data.languagesNote', { count: number.format(total) })}</span>
            </div>
            <LanguageDonut slices={slices} total={total} />
          </div>
        )}
      </div>

      {oldestFirst.length > 1 && (
        <div className="data-pair">
          <div>
            <div className="data-label-text">
              {t('data.discovered')}
              <span>{t('data.discoveredNote')}</span>
            </div>
            <div className="data-small-num">
              {number.format(latestRun?.discovered ?? 0)}
              <span className="data-unit">{t('data.unit')}</span>
            </div>
            <DiscoveredGrass runs={oldestFirst} />
          </div>
          <div>
            <div className="data-label-text">
              {t('data.duration')}
              <span>{t('data.durationNote')}</span>
            </div>
            <div className="data-small-num">{duration(latestRun?.durationSeconds ?? null)}</div>
            <DurationTimeline runs={oldestFirst} />
          </div>
        </div>
      )}

      {untracked && <UntrackedReasons data={untracked} />}

      {latestRun && (
        <div className="data-receipt">
          <div className="data-latest">
            <b>{t('data.collected', { date: runDay(latestRun.startedAt) })}</b>
            <span>
              <em>{t('data.new')}</em>
              <b>
                {number.format(latestRun.discovered ?? 0)}
                {t('data.unit')}
              </b>
            </span>
            <span>
              <em>{t('data.took')}</em>
              <b>{duration(latestRun.durationSeconds)}</b>
            </span>
          </div>
          <div className="data-row head">
            <span>{t('data.colDate')}</span>
            <span>{t('data.colTracked')}</span>
            <span>{t('data.new')}</span>
            <span>{t('data.took')}</span>
          </div>
          {finished.slice(1).map((r) => {
            const failed = r.failureRatio != null && r.failureRatio > 0
            const tracked = (r.tracked ?? 0) + (r.alreadyCaptured ?? 0)
            return (
              <div key={r.startedAt} className={failed ? 'data-row warn' : 'data-row'}>
                <span className="dim">
                  {runDay(r.startedAt)}
                  {failed && <span className="data-flag">{t('data.failed', { pct: ((r.failureRatio ?? 0) * 100).toFixed(1) })}</span>}
                </span>
                <span>{number.format(tracked)}</span>
                <span className="dim">+{number.format(r.discovered ?? 0)}</span>
                <span className="dim">{duration(r.durationSeconds)}</span>
              </div>
            )
          })}
        </div>
      )}
    </section>
  )
}
