import { useState } from 'react'
import type { PickItem } from './api'
import { useT } from './i18n'
import SaveButton from './SaveButton'
import { ageDays, loadSeen, pickNumber, repoUrl, saveSeen, signed } from './pickUtil'

type Props = {
  picks: PickItem[] | null
  error: string | null
  onShowHistory: (fullName: string) => void
  // 리포 이름으로 찾는 AI 요약. 서버가 공개 시각이 지난 픽의 요약만 주므로 있는 그대로 보여 준다.
  summaries?: Map<string, string>
}

function Heart({ active }: { active: boolean }) {
  return (
    <svg className={active ? 'pick-heart' : 'pick-heart off'} width="13" height="13" viewBox="0 0 16 16" aria-hidden="true">
      <path d="M8 14s-5.5-3.4-5.5-7.2C2.5 4.6 4 3.2 5.7 3.2c1 0 1.8.5 2.3 1.3.5-.8 1.3-1.3 2.3-1.3 1.7 0 3.2 1.4 3.2 3.6C13.5 10.6 8 14 8 14z" />
    </svg>
  )
}

// 지난 리포는 한 번에 이만큼만 보여 주고 나머지는 페이지로 넘긴다.
const PAST_PER_PAGE = 8

function Pick({ picks, error, onShowHistory, summaries }: Props) {
  const { t } = useT()
  const [seen, setSeen] = useState<string[]>(loadSeen)
  const [pastPage, setPastPage] = useState(1)

  function markSeen(fullName: string) {
    if (seen.includes(fullName)) return
    const next = [...seen, fullName]
    setSeen(next)
    saveSeen(next)
  }

  function badge(pick: PickItem) {
    return pick.source === 'rising' && pick.ratio != null
      ? t('pick.risingBadge', { ratio: pick.ratio.toFixed(1) })
      : t('pick.dailyBadge', { rank: pick.sourceRank })
  }

  if (error) return <p className="message">{t('loadFailed', { error })}</p>
  if (!picks) return <p className="message">{t('loading')}</p>
  if (picks.length === 0) return <p className="message">{t('pick.empty')}</p>

  const [today, ...past] = picks
  const url = repoUrl(today.fullName)
  const days = ageDays(today)
  const title = today.descriptionKo ?? today.description ?? today.fullName
  const pageCount = Math.ceil(past.length / PAST_PER_PAGE)
  const page = Math.min(pastPage, Math.max(pageCount, 1))
  const pastShown = past.slice((page - 1) * PAST_PER_PAGE, page * PAST_PER_PAGE)

  return (
    <section className="pick">
      <article className="pick-card">
        <div className="pick-card-head">
          <span>{t('pick.header')}</span>
          <span>
            {today.pickedOn.replaceAll('-', '.')}
            {today.slot != null && `, ${today.slot}/3`}
          </span>
        </div>
        <span className="pick-badge">{badge(today)}</span>
        <h2 className="pick-title">{title}</h2>
        <p className="pick-meta">
          <span className="pick-name">{today.fullName}</span>
          {today.language && `, ${today.language}`}
          {days != null && `, ${t('pick.age', { days })}`}
          {`, ${t('pick.totalStars', { count: pickNumber.format(today.stars) })}`}
        </p>
        {today.descriptionKo && today.description && <p className="pick-original">{today.description}</p>}
        {summaries?.get(today.fullName) && (
          <p className="ai-summary pick-ai" title={t('ai.note')}>
            <span className="ai-tag">{t('ai.tag')}</span>
            {summaries.get(today.fullName)}
            <span className="ai-note pick-ai-note">{t('ai.note')}</span>
          </p>
        )}

        <div className="pick-stats">
          <div className="pick-stat">
            <div className="pick-label">
              {t('pick.stat.stars')} <span>(in one day)</span>
            </div>
            <div className="pick-num grow">{signed(today.gained)}</div>
            {today.gained7d != null && (
              <div className="pick-sub">
                {signed(today.gained7d)} <span>(in one week)</span>
              </div>
            )}
          </div>
          <div className="pick-stat">
            <div className="pick-label">
              {t('pick.stat.forks')} <span>(in one day)</span>
            </div>
            <div className="pick-num grow">{today.forksGained != null ? signed(today.forksGained) : '-'}</div>
            {today.forksGained7d != null && (
              <div className="pick-sub">
                {signed(today.forksGained7d)} <span>(in one week)</span>
              </div>
            )}
          </div>
          <div className="pick-stat">
            <div className="pick-label">
              {t('pick.stat.prs')} <span>(open now)</span>
            </div>
            <div className="pick-num info">{today.openPrs != null ? pickNumber.format(today.openPrs) : '-'}</div>
            {today.openIssues != null && (
              <div className="pick-sub">
                {t('pick.issues', { count: pickNumber.format(today.openIssues) })} <span>(open now)</span>
              </div>
            )}
          </div>
          <div className="pick-stat">
            <div className="pick-label">
              <Heart active={(today.sponsors ?? 0) > 0} />
              {t('pick.stat.sponsors')} <span>(sponsors)</span>
            </div>
            {today.sponsors == null ? (
              <div className="pick-num">-</div>
            ) : today.sponsors > 0 ? (
              <div className="pick-num love">{pickNumber.format(today.sponsors)}</div>
            ) : (
              <div className="pick-num none">{t('pick.none')}</div>
            )}
            <div className="pick-sub">GitHub Sponsors</div>
          </div>
        </div>

        {today.topics.length > 0 && (
          <div className="pick-topics">
            {today.topics.slice(0, 8).map((topic) => (
              <span key={topic} className="pick-topic">
                {topic}
              </span>
            ))}
          </div>
        )}

        <div className="pick-actions">
          {url && (
            <a className="pick-primary" href={url} target="_blank" rel="noreferrer" onClick={() => markSeen(today.fullName)}>
              {t('pick.github')}
            </a>
          )}
          <button type="button" className="pick-link" onClick={() => onShowHistory(today.fullName)}>
            {t('pick.history')}
          </button>
          <SaveButton fullName={today.fullName} />
          {seen.includes(today.fullName) ? (
            <span className="pick-link done">✓ {t('pick.seen')}</span>
          ) : (
            <button type="button" className="pick-link" onClick={() => markSeen(today.fullName)}>
              {t('pick.markSeen')}
            </button>
          )}
        </div>
      </article>

      {past.length > 0 && (
        <>
          <div className="pick-past-head">
            <h3 className="pick-past-title">{t('pick.past')}</h3>
            {pageCount > 1 && (
              <nav className="pager" aria-label={t('pick.pages')}>
                <button type="button" aria-label={t('pick.prevPage')} disabled={page === 1} onClick={() => setPastPage(page - 1)}>
                  ‹
                </button>
                {Array.from({ length: pageCount }, (_, index) => index + 1).map((number) => (
                  <button
                    key={number}
                    type="button"
                    aria-label={t('pick.page', { page: number })}
                    aria-current={number === page ? 'page' : undefined}
                    onClick={() => setPastPage(number)}
                  >
                    {number}
                  </button>
                ))}
                <button type="button" aria-label={t('pick.nextPage')} disabled={page === pageCount} onClick={() => setPastPage(page + 1)}>
                  ›
                </button>
              </nav>
            )}
          </div>
          <ul className="pick-past">
            {pastShown.map((pick) => {
              const pastUrl = repoUrl(pick.fullName)
              const isSeen = seen.includes(pick.fullName)
              return (
                <li key={`${pick.pickedOn}-${pick.slot ?? 0}-${pick.fullName}`} className={isSeen ? 'pick-past-card seen' : 'pick-past-card'}>
                  <div className="pick-past-meta">
                    {pick.pickedOn.slice(5).replace('-', '.')}, {badge(pick)}
                    {isSeen && `, ${t('pick.seen')}`}
                  </div>
                  {pastUrl ? (
                    <a className="pick-past-name" href={pastUrl} target="_blank" rel="noreferrer" onClick={() => markSeen(pick.fullName)}>
                      {pick.fullName}
                    </a>
                  ) : (
                    <span className="pick-past-name">{pick.fullName}</span>
                  )}
                  {(pick.descriptionKo ?? pick.description) && (
                    <p className="pick-past-desc">{pick.descriptionKo ?? pick.description}</p>
                  )}
                  <button type="button" className="pick-link small" onClick={() => onShowHistory(pick.fullName)}>
                    {t('pick.history')}
                  </button>
                </li>
              )
            })}
          </ul>
        </>
      )}
    </section>
  )
}

export default Pick
