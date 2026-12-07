import { useState, type FormEvent } from 'react'
import { fetchSearch, type SearchItem, type SearchResponse } from './api'

const EXAMPLES = ['agent', 'llm', 'rust', 'vector database']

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
  return (
    <li className="card">
      <div className="card-head">
        <span className="card-rank">{item.rank}</span>
        <a href={item.htmlUrl} target="_blank" rel="noreferrer" className="card-name">
          {item.fullName}
        </a>
        {mark}
        <button type="button" className="history-btn" onClick={() => onShowHistory(item.fullName)}>
          상세
        </button>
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

function Search({ onShowHistory }: { onShowHistory: (fullName: string) => void }) {
  const [input, setInput] = useState('')
  const [compare, setCompare] = useState(false)
  const [results, setResults] = useState<Results | null>(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function run(query: string, withCompare: boolean) {
    const q = query.trim()
    if (!q) return
    setInput(q)
    setLoading(true)
    setError(null)
    try {
      const [trend, plain] = await Promise.all([
        fetchSearch(q, true),
        withCompare ? fetchSearch(q, false) : Promise.resolve(null),
      ])
      setResults({ trend, plain })
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setLoading(false)
    }
  }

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
          placeholder="리포 이름, 설명, 토픽으로 검색"
          aria-label="검색어"
          onChange={(e) => setInput(e.target.value)}
        />
        <button type="submit" className="search-button">
          검색
        </button>
      </form>

      <div className="search-options">
        <div className="examples">
          {EXAMPLES.map((q) => (
            <button key={q} type="button" className="sort" onClick={() => run(q, compare)}>
              {q}
            </button>
          ))}
        </div>
        <label className="compare-toggle">
          <input type="checkbox" checked={compare} onChange={toggleCompare} />
          랭킹 비교
        </label>
      </div>

      {error && <p className="message">검색하지 못했습니다 ({error})</p>}
      {loading && <p className="message">검색 중</p>}
      {!loading && results && results.trend.items.length === 0 && (
        <p className="message">"{results.trend.query}"에 맞는 리포가 없습니다</p>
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
            <h2 className="compare-title">BM25만</h2>
            <p className="compare-desc">이름·토픽·설명의 글자 일치로만 순위를 매깁니다</p>
            <ul className="cards">
              {results.plain.items.map((item) => (
                <Card key={item.fullName} item={item} onShowHistory={onShowHistory} />
              ))}
            </ul>
          </div>
          <div>
            <h2 className="compare-title">BM25 + 별 증가량</h2>
            <p className="compare-desc">글자 일치에 최근 별 증가량을 더해 순위를 매깁니다</p>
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
