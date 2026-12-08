import { useEffect, useState } from 'react'
import { fetchLanguageTrend, fetchTopics, type LanguageTrendResponse, type TopicGroupResponse } from './api'
import { useT, type Key } from './i18n'

type Props = {
  onShowHistory: (fullName: string) => void
}

function TopicChange({
  current,
  previous,
  labelKey = 'topics.change',
}: {
  current: number
  previous: number | null
  labelKey?: Key
}) {
  const { t } = useT()
  if (previous === null) return null
  const diff = current - previous
  const label = t(labelKey, { previous, current })
  if (diff > 0) return <span className="change up" title={label}> ▲{diff}</span>
  if (diff < 0) return <span className="change down" title={label}> ▼{-diff}</span>
  return <span className="change same" title={label}> -</span>
}

const SHOWN_LANGUAGES = 8

// 언어 순위는 보조 정보라, 불러오지 못하면 트렌딩 분야만 보여 준다.
function LanguageRanking() {
  const { t } = useT()
  const [data, setData] = useState<LanguageTrendResponse | null>(null)

  useEffect(() => {
    let cancelled = false
    fetchLanguageTrend()
      .then((result) => {
        if (!cancelled) setData(result)
      })
      .catch(() => {})
    return () => {
      cancelled = true
    }
  }, [])

  if (!data || data.languages.length === 0) return null
  return (
    <section className="lang-ranking" title={t('langRank.desc')}>
      <span className="lang-ranking-title">{t('langRank.title')}</span>
      <ol className="lang-ranking-list">
        {data.languages.slice(0, SHOWN_LANGUAGES).map((l) => (
          <li key={l.language} className="tag">
            {l.language} <strong>{l.count}</strong>
            <TopicChange current={l.count} previous={l.previousCount} labelKey="langRank.change" />
          </li>
        ))}
      </ol>
    </section>
  )
}

function Topics({ onShowHistory }: Props) {
  const { t } = useT()
  const [data, setData] = useState<TopicGroupResponse | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    fetchTopics()
      .then((result) => {
        if (!cancelled) setData(result)
      })
      .catch((e: Error) => {
        if (!cancelled) setError(e.message)
      })
    return () => {
      cancelled = true
    }
  }, [])

  if (error) return <p className="message">{t('loadFailed', { error })}</p>
  if (!data) return <p className="message">{t('loading')}</p>

  return (
    <section className="topics">
      {data.from && data.to && (
        <p className="period">
          {data.from} → {data.to}
        </p>
      )}
      <LanguageRanking />
      {data.groups.length === 0 ? (
        <p className="message">{t('topics.empty')}</p>
      ) : (
        <ul className="cards">
          {data.groups.map((group) => (
            <li key={group.name + group.repos[0].fullName} className="card">
              <div className="card-head">
                <span className="card-name">{group.name}</span>
                <span className="topic-count">
                  {t('topics.repos', { count: group.repos.length })}
                  <TopicChange current={group.topicRepos} previous={group.previousTopicRepos} />
                </span>
              </div>
              <div className="card-meta topic-tags">
                {group.topics.map((t) => (
                  <span key={t} className="tag">
                    {t}
                  </span>
                ))}
              </div>
              <ul className="topic-repos">
                {group.repos.map((repo) => (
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
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

export default Topics
