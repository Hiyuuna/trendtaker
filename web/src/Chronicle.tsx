import { useEffect, useMemo, useState } from 'react'
import {
  fetchChronicleChapter,
  fetchChronicleDex,
  fetchChronicleIndex,
  type ChronicleChapter,
  type ChronicleDex,
  type DexEntry,
} from './api'
import { useT } from './i18n'

type Props = {
  onShowHistory: (fullName: string) => void
}

type Mode = 'chapter' | 'dex'
type DexSort = 'no' | 'days' | 'wins' | 'peak'

const numberFormat = new Intl.NumberFormat('ko-KR')

// 연대기는 주소로 바로 열 수 있다: #chronicle, #chronicle/2026-12, #chronicle/dex. 장을 공유할 때 쓴다.
export const CHRONICLE_HASH = '#chronicle'
const MONTH = /^\d{4}-\d{2}$/

function fromHash(): { mode: Mode; month: string | null } {
  const rest = location.hash.startsWith(CHRONICLE_HASH) ? location.hash.slice(CHRONICLE_HASH.length + 1) : ''
  if (rest === 'dex') return { mode: 'dex', month: null }
  return { mode: 'chapter', month: MONTH.test(rest) ? rest : null }
}

function monthDays(month: string): string[] {
  const [year, mon] = month.split('-').map(Number)
  const length = new Date(Date.UTC(year, mon, 0)).getUTCDate()
  return Array.from({ length }, (_, i) => `${month}-${String(i + 1).padStart(2, '0')}`)
}

// 도서 목록처럼 읽히게 한다: 번호, 이름, 점선, 값. 막대는 쓰지 않고, 색은 강조색 하나만 쓴다.
function Chapter({ chapter, onShowHistory, onMove }: { chapter: ChronicleChapter; onShowHistory: Props['onShowHistory']; onMove: (month: string) => void }) {
  const { t, lang } = useT()
  const days = useMemo(() => monthDays(chapter.month), [chapter.month])
  const championOf = useMemo(() => new Map(chapter.champions.map((c) => [c.day, c])), [chapter])
  const peak = useMemo(
    () => chapter.champions.reduce<ChronicleChapter['champions'][number] | null>((best, c) => (best === null || c.gained > best.gained ? c : best), null),
    [chapter],
  )
  const [year, mon] = chapter.month.split('-')
  const share = (count: number) => (chapter.days > 0 ? Math.round((count / chapter.days) * 100) : 0)
  const fields = [
    ['chron.languages', chapter.languages],
    ['chron.topics', chapter.topics],
  ] as const

  return (
    <article className="chron-chapter">
      <header className="chron-head">
        <div>
          <p className="chron-kicker">{t('chron.kicker')}</p>
          <h2>{lang === 'en' ? chapter.month : `${year}년 ${Number(mon)}월`}</h2>
        </div>
        <dl className="chron-stats">
          <div><dd>{chapter.days}</dd><dt>{t('chron.stat.days')}</dt></div>
          <div><dd>{chapter.repos}</dd><dt>{t('chron.stat.repos')}</dt></div>
          <div><dd>{chapter.championCounts.length}</dd><dt>{t('chron.stat.champions')}</dt></div>
          {peak && <div><dd>+{numberFormat.format(peak.gained)}</dd><dt>{t('chron.stat.peak')}</dt></div>}
        </dl>
      </header>

      <div className="chron-columns">
        <section>
          <h3><span className="chron-shelf">01</span>{t('chron.champions')}</h3>
          <ol className="chron-ledger">
            {chapter.championCounts.map((repo, index) => (
              <li key={repo.fullName}>
                <div className="chron-entry">
                  <span className="chron-no">{String(index + 1).padStart(2, '0')}</span>
                  <button type="button" className="chron-name" onClick={() => onShowHistory(repo.fullName)}>{repo.fullName}</button>
                  <span className="chron-leader" aria-hidden="true" />
                  <span className="chron-value">{t('chron.daysCount', { count: repo.days })}</span>
                </div>
                <div className="chron-strip" role="img" aria-label={t('chron.stripLabel', { name: repo.fullName, count: repo.days })}>
                  {days.map((day) => {
                    const champion = championOf.get(day)
                    const state = !champion ? 'none' : champion.fullName === repo.fullName ? 'on' : 'off'
                    return <span key={day} className={`chron-tick ${state}`} title={champion ? `${day} ${champion.fullName}` : `${day} ${t('chron.noRecord')}`} />
                  })}
                </div>
              </li>
            ))}
          </ol>
          {peak && (
            <p className="chron-foot">
              {t('chron.peakLine', { day: peak.day.slice(5), name: peak.fullName, gained: numberFormat.format(peak.gained) })}
            </p>
          )}
        </section>

        <div>
          <section>
            <h3><span className="chron-shelf">02</span>{t('chron.stayers')}</h3>
            <ol className="chron-ledger">
              {chapter.stayers.map((repo, index) => (
                <li key={repo.fullName}>
                  <div className="chron-entry">
                    <span className="chron-no">{String(index + 1).padStart(2, '0')}</span>
                    <button type="button" className="chron-name" onClick={() => onShowHistory(repo.fullName)}>{repo.fullName}</button>
                    <span className="chron-leader" aria-hidden="true" />
                    <span className="chron-value">
                      {t('chron.daysCount', { count: repo.days })}
                      <small>{share(repo.days)}%</small>
                    </span>
                  </div>
                </li>
              ))}
            </ol>
          </section>

          {chapter.newcomers.length > 0 && (
            <section>
              <h3><span className="chron-shelf">03</span>{t('chron.newcomers')}</h3>
              <ol className="chron-ledger">
                {chapter.newcomers.map((repo) => (
                  <li key={repo.fullName}>
                    <div className="chron-entry">
                      <span className="chron-no">{repo.firstSeenOn.slice(5).replace('-', '.')}</span>
                      <button type="button" className="chron-name" onClick={() => onShowHistory(repo.fullName)}>{repo.fullName}</button>
                      <span className="chron-leader" aria-hidden="true" />
                      <span className="chron-value">
                        {t('chron.rankValue', { rank: repo.bestRank })}
                        <small>{t('chron.daysCount', { count: repo.days })}</small>
                      </span>
                    </div>
                  </li>
                ))}
              </ol>
              <p className="chron-foot">{t('chron.newcomerNote')}</p>
            </section>
          )}
        </div>
      </div>

      {(chapter.languages.length > 0 || chapter.topics.length > 0) && (
        <section>
          <h3><span className="chron-shelf">04</span>{t('chron.fields')}</h3>
          <div className="chron-fields">
            {fields.map(([label, list]) => {
              if (list.length === 0) return null
              return (
                <div key={label}>
                  <p className="chron-field-label">{t(label)}</p>
                  <ol className="chron-ledger">
                    {list.map((field, index) => (
                      <li key={field.name}>
                        <div className="chron-entry">
                          <span className="chron-no">{String(index + 1).padStart(2, '0')}</span>
                          <span className="chron-name plain">{field.name}</span>
                          <span className="chron-leader" aria-hidden="true" />
                          <span className="chron-value">
                            {field.previousRepos !== null && <small className="before">{field.previousRepos} →</small>}
                            {field.repos}
                          </span>
                        </div>
                      </li>
                    ))}
                  </ol>
                </div>
              )
            })}
          </div>
        </section>
      )}

      {chapter.weeklies.length > 0 && (
        <section>
          <h3><span className="chron-shelf">05</span>{t('chron.weeklies')}</h3>
          {chapter.weeklies.map((weekly) => (
            <details key={weekly.to ?? ''} className="chron-weekly">
              <summary>
                {weekly.from?.slice(5)} → {weekly.to?.slice(5)}
                <span className="chron-sub">{t('chron.weeklyCount', { count: weekly.items.length })}</span>
              </summary>
              <ol>
                {weekly.items.map((item) => (
                  <li key={item.fullName}>
                    <strong>{item.fullName}</strong>
                    <span className="chron-sub">+{numberFormat.format(item.starsGained)}</span>
                    <p>{lang === 'en' && item.bodyEn ? item.bodyEn : item.body}</p>
                  </li>
                ))}
              </ol>
            </details>
          ))}
        </section>
      )}

      <nav className="chron-nav">
        <button type="button" disabled={!chapter.previousMonth} onClick={() => chapter.previousMonth && onMove(chapter.previousMonth)}>
          ← {chapter.previousMonth ?? t('chron.noPrevious')}
        </button>
        <button type="button" disabled={!chapter.nextMonth} onClick={() => chapter.nextMonth && onMove(chapter.nextMonth)}>
          {chapter.nextMonth ?? t('chron.noNext')} →
        </button>
      </nav>
      <p className="chron-note">{t('chron.note')}</p>
    </article>
  )
}

function Dex({ dex, onShowHistory }: { dex: ChronicleDex; onShowHistory: Props['onShowHistory'] }) {
  const { t } = useT()
  const [sort, setSort] = useState<DexSort>('no')
  const entries = useMemo(() => {
    const by: Record<DexSort, (a: DexEntry, b: DexEntry) => number> = {
      no: (a, b) => a.no - b.no,
      days: (a, b) => b.days - a.days || a.no - b.no,
      wins: (a, b) => b.wins - a.wins || b.days - a.days || a.no - b.no,
      peak: (a, b) => b.peakGain - a.peakGain || a.no - b.no,
    }
    return [...dex.entries].sort(by[sort])
  }, [dex, sort])
  const sorts: DexSort[] = ['no', 'days', 'wins', 'peak']
  // 기록 전체에서 한 리포씩 뽑는 세 가지 기록. 같은 값이면 먼저 등장한 리포.
  const records = useMemo(() => {
    const top = (score: (e: DexEntry) => number) =>
      dex.entries.reduce<DexEntry | null>((best, e) => (best === null || score(e) > score(best) ? e : best), null)
    const wins = top((e) => e.wins)
    const days = top((e) => e.days)
    const peak = top((e) => e.peakGain)
    return [
      wins && wins.wins > 0 ? { label: 'chron.record.wins' as const, entry: wins, value: t('chron.daysCount', { count: wins.wins }) } : null,
      days ? { label: 'chron.record.days' as const, entry: days, value: t('chron.daysCount', { count: days.days }) } : null,
      peak ? { label: 'chron.record.peak' as const, entry: peak, value: `+${numberFormat.format(peak.peakGain)}` } : null,
    ].filter((r) => r !== null)
  }, [dex, t])

  return (
    <div className="chron-dex">
      <p className="chron-meta">{t('chron.dexMeta', { count: dex.total, from: dex.firstDay ?? '', to: dex.lastDay ?? '' })}</p>
      {records.length > 0 && (
        <section className="chron-dex-records">
          <h3><span className="chron-shelf">00</span>{t('chron.records')}</h3>
          <ol className="chron-ledger">
            {records.map((record) => (
              <li key={record.label}>
                <div className="chron-entry">
                  <span className="chron-record-label">{t(record.label)}</span>
                  <span className="chron-leader" aria-hidden="true" />
                  <button type="button" className="chron-name" onClick={() => onShowHistory(record.entry.fullName)}>{record.entry.fullName}</button>
                  <span className="chron-value">{record.value}</span>
                </div>
              </li>
            ))}
          </ol>
        </section>
      )}
      <div className="chron-sorts" role="group" aria-label={t('chron.dexSort')}>
        {sorts.map((value) => (
          <button key={value} type="button" className={sort === value ? 'active' : ''} aria-pressed={sort === value} onClick={() => setSort(value)}>
            {t(`chron.sort.${value}`)}
          </button>
        ))}
      </div>
      <ol className="chron-ledger chron-dex-list">
        {entries.map((entry) => (
          <li key={entry.no}>
            <div className="chron-entry">
              <span className="chron-no">{String(entry.no).padStart(3, '0')}</span>
              <button type="button" className="chron-name" onClick={() => onShowHistory(entry.fullName)}>{entry.fullName}</button>
              <span className="chron-leader" aria-hidden="true" />
              <span className="chron-value">
                {t('chron.daysCount', { count: entry.days })}
                <small>{t('chron.rankValue', { rank: entry.bestRank })}</small>
              </span>
            </div>
            <p className="chron-dex-meta">
              {entry.language && <span>{entry.language}</span>}
              <span title={entry.firstDay}>{t('chron.dex.first')} {entry.firstDay.slice(2).replaceAll('-', '.')}</span>
              {entry.wins > 0 && <span className="chron-win">{t('chron.dex.winsBadge', { count: entry.wins })}</span>}
              <span>{t('chron.dex.peak')} +{numberFormat.format(entry.peakGain)}</span>
              <span>{t('chron.dex.stars')} {numberFormat.format(entry.stars)}</span>
            </p>
          </li>
        ))}
      </ol>
      <p className="chron-note">{t('chron.dexNote')}</p>
    </div>
  )
}

function Chronicle({ onShowHistory }: Props) {
  const { t } = useT()
  const [mode, setMode] = useState<Mode>(() => fromHash().mode)
  const [month, setMonth] = useState<string | null>(() => fromHash().month)
  const [chapter, setChapter] = useState<ChronicleChapter | null>(null)
  const [dex, setDex] = useState<ChronicleDex | null>(null)
  const [state, setState] = useState<'loading' | 'ready' | 'empty' | 'error'>('loading')

  useEffect(() => {
    let cancelled = false
    fetchChronicleIndex()
      .then((index) => {
        if (cancelled) return
        if (index.months.length === 0) setState('empty')
        // 주소에 적힌 달이 기록에 없으면 가장 최근 달을 연다.
        else setMonth((asked) => (asked && index.months.includes(asked) ? asked : index.months[0]))
      })
      .catch(() => !cancelled && setState('error'))
    return () => {
      cancelled = true
    }
  }, [])

  useEffect(() => {
    if (month === null) return
    let cancelled = false
    fetchChronicleChapter(month)
      .then((result) => {
        if (cancelled) return
        setChapter(result)
        setState('ready')
      })
      .catch(() => !cancelled && setState('error'))
    return () => {
      cancelled = true
    }
  }, [month])

  useEffect(() => {
    if (mode !== 'dex' || dex !== null) return
    let cancelled = false
    fetchChronicleDex()
      .then((result) => !cancelled && setDex(result))
      .catch(() => !cancelled && setState('error'))
    return () => {
      cancelled = true
    }
  }, [mode, dex])

  // 지금 보는 장을 주소에 적어 두고, 연대기를 떠나면 지운다. 뒤로 가기 기록은 늘리지 않는다.
  useEffect(() => {
    const hash = mode === 'dex' ? `${CHRONICLE_HASH}/dex` : month ? `${CHRONICLE_HASH}/${month}` : CHRONICLE_HASH
    history.replaceState(null, '', location.pathname + location.search + hash)
  }, [mode, month])
  useEffect(() => () => history.replaceState(null, '', location.pathname + location.search), [])

  if (state === 'error') return <p className="status error">{t('chron.error')}</p>
  if (state === 'empty') return <p className="status">{t('chron.empty')}</p>

  return (
    <div className="chron">
      <div className="chron-modes" role="group" aria-label={t('view.chronicle')}>
        <button type="button" className={mode === 'chapter' ? 'active' : ''} aria-pressed={mode === 'chapter'} onClick={() => setMode('chapter')}>
          {t('chron.mode.chapter')}
        </button>
        <button type="button" className={mode === 'dex' ? 'active' : ''} aria-pressed={mode === 'dex'} onClick={() => setMode('dex')}>
          {t('chron.mode.dex')}
        </button>
      </div>
      {mode === 'chapter' && chapter && <Chapter chapter={chapter} onShowHistory={onShowHistory} onMove={setMonth} />}
      {mode === 'dex' && dex && <Dex dex={dex} onShowHistory={onShowHistory} />}
      {((mode === 'chapter' && !chapter) || (mode === 'dex' && !dex)) && <p className="status">{t('chron.loading')}</p>}
    </div>
  )
}

export default Chronicle
