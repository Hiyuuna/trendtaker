import { useEffect, useRef, useState, type FormEvent } from 'react'
import { fetchSearch, type SearchItem, type SearchResponse } from './api'
import { useT } from './i18n'
import SaveButton from './SaveButton'

// 이번 주 키워드를 아직 못 받았거나 너무 적을 때 보여 줄 예제
const FALLBACK_EXAMPLES = ['agent', 'llm', 'rust', 'vector database']
const SHOWN_EXAMPLES = 4

const numberFormat = new Intl.NumberFormat('ko-KR')

type Results = { plain: SearchResponse | null; trend: SearchResponse }

function movement(item: SearchItem, plain: SearchItem[]) {
  const before = plain.find((p) => p.fullName === item.fullName)
  if (!before) return <span className="change new">NEW</span>
  const diff = before.rank - item.rank
  if (diff > 0) return <span className="change up">▲{diff}</span>
  if (diff < 0) return <span className="change down">▼{-diff}</span>
  return <span className="change same">–</span>
}

function Card({
  item,
  mark,
  onShowHistory,
}: {
  item: SearchItem
  mark?: React.ReactNode
  onShowHistory: (fullName: string) => void
}) {
  const { t } = useT()
  return (
    <li className="card">
      <div className="card-head">
        <span className="card-rank">{item.rank}</span>
        <a href={item.htmlUrl} target="_blank" rel="noreferrer" className="card-name">
          {item.fullName}
        </a>
        {mark}
        <button type="button" className="history-btn" onClick={() => onShowHistory(item.fullName)}>
          {t('detail')}
        </button>
        <SaveButton fullName={item.fullName} />
      </div>
      {item.description && <p className="card-desc">{item.description}</p>}
      <div className="card-meta">
        {item.language && <span className="tag lang">{item.language}</span>}
        {item.topics.slice(0, 4).map((t) => (
          <span key={t} className="tag">
            {t}
          </span>
        ))}
        <span className="card-stars">
          ★ {numberFormat.format(item.stars)}
          {item.gained > 0 && <span className="gained"> +{numberFormat.format(item.gained)}</span>}
        </span>
      </div>
    </li>
  )
}

type Props = {
  onShowHistory: (fullName: string) => void
  // 이번 주 키워드 이름. 검색 예제로 쓴다.
  keywords?: string[]
  // 다른 화면에서 키워드를 눌러 들어왔을 때 바로 검색할 말
  initialQuery?: string
  // 결과가 없을 때 제보 화면으로 보낸다. 검색어가 owner/name 모양이면 그 이름을 넘긴다.
  onSuggestRepo?: (fullName: string) => void
}

const REPO_NAME = /^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/

function Search({ onShowHistory, keywords = [], initialQuery = '', onSuggestRepo }: Props) {
  const { t } = useT()
  const examples = keywords.length >= SHOWN_EXAMPLES ? keywords.slice(0, SHOWN_EXAMPLES) : FALLBACK_EXAMPLES
  const [input, setInput] = useState(initialQuery)
  const [compare, setCompare] = useState(false)
  const [results, setResults] = useState<Results | null>(null)
  const [loading, setLoading] = useState(initialQuery !== '')
  const [error, setError] = useState<string | null>(null)
  // 응답이 늦게 온 이전 검색이 화면을 덮지 않도록 마지막 요청 번호만 반영한다.
  const latest = useRef(0)

  async function run(query: string, withCompare: boolean) {
    const q = query.trim()
    if (!q) return
    setInput(q)
    const id = ++latest.current
    setLoading(true)
    setError(null)
    try {
      const [trend, plain] = await Promise.all([
        fetchSearch(q, true),
        withCompare ? fetchSearch(q, false) : Promise.resolve(null),
      ])
      if (id !== latest.current) return
      setResults({ trend, plain })
    } catch (e) {
      if (id !== latest.current) return
      setError((e as Error).message)
    } finally {
      if (id === latest.current) setLoading(false)
    }
  }

  // 키워드를 눌러 들어온 경우 화면이 뜨자마자 그 말로 검색한다.
  useEffect(() => {
    if (!initialQuery) return
    const id = ++latest.current
    fetchSearch(initialQuery, true)
      .then((trend) => {
        if (id === latest.current) setResults({ trend, plain: null })
      })
      .catch((e: Error) => {
        if (id === latest.current) setError(e.message)
      })
      .finally(() => {
        if (id === latest.current) setLoading(false)
      })
  }, [initialQuery])

  function onSubmit(e: FormEvent) {
    e.preventDefault()
    run(input, compare)
  }

  function toggleCompare() {
    const next = !compare
    setCompare(next)
    if (results) run(results.trend.query, next)
  }

  return (
    <section className="search">
      <form className="search-form" onSubmit={onSubmit}>
        <input
          className="search-input"
          type="search"
          value={input}
          placeholder={t('search.placeholder')}
          aria-label={t('search.aria')}
          onChange={(e) => setInput(e.target.value)}
        />
        <button type="submit" className="search-button">
          {t('search.button')}
        </button>
      </form>

      <div className="search-options">
        <div className="examples">
          {examples.map((q) => (
            <button key={q} type="button" className="sort" onClick={() => run(q, compare)}>
              {q}
            </button>
          ))}
        </div>
        <label className="compare-toggle">
          <input type="checkbox" checked={compare} onChange={toggleCompare} />
          {t('search.compare')}
        </label>
      </div>

      {error && <p className="message">{t('search.failed', { error })}</p>}
      {loading && <p className="message">{t('search.loading')}</p>}
      {!loading && results && results.trend.items.length === 0 && (
        <div className="message">
          <p>{t('search.empty', { query: results.trend.query })}</p>
          {onSuggestRepo && (
            <p>
              {t('search.notTracked')}{' '}
              <button
                type="button"
                className="history-btn"
                onClick={() => onSuggestRepo(REPO_NAME.test(results.trend.query.trim()) ? results.trend.query.trim() : '')}
              >
                {t('search.suggest')}
              </button>
            </p>
          )}
        </div>
      )}

      {!loading && results && results.trend.items.length > 0 && !results.plain && (
        <ul className="cards">
          {results.trend.items.map((item) => (
            <Card key={item.fullName} item={item} onShowHistory={onShowHistory} />
          ))}
        </ul>
      )}

      {!loading && results && results.trend.items.length > 0 && results.plain && (
        <div className="compare">
          <div>
            <h2 className="compare-title">{t('compare.plain')}</h2>
            <p className="compare-desc">{t('compare.plainDesc')}</p>
            <ul className="cards">
              {results.plain.items.map((item) => (
                <Card key={item.fullName} item={item} onShowHistory={onShowHistory} />
              ))}
            </ul>
          </div>
          <div>
            <h2 className="compare-title">{t('compare.trend')}</h2>
            <p className="compare-desc">{t('compare.trendDesc')}</p>
            <ul className="cards">
              {results.trend.items.map((item) => (
                <Card
                  key={item.fullName}
                  item={item}
                  mark={movement(item, results.plain!.items)}
                  onShowHistory={onShowHistory}
                />
              ))}
            </ul>
          </div>
        </div>
      )}
    </section>
  )
}

export default Search
