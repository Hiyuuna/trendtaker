import { useEffect, useState } from 'react'
import type { TopicKeyword } from './api'
import { useT } from './i18n'

type Props = {
  keywords: TopicKeyword[]
  onSearch: (query: string) => void
  // 넓은 화면의 옆 칸에서는 처음부터 펼쳐 둔다.
  defaultOpen?: boolean
}

// 접힌 한 줄에서 다음 키워드로 넘어가는 간격
const ROLL_MS = 2500

function Movement({ keyword }: { keyword: TopicKeyword }) {
  // 지난주가 없으면 비교할 수 없으니 아무것도 보여 주지 않는다.
  if (keyword.previousRepos == null) return null
  if (keyword.previousRank == null) return <span className="change new">NEW</span>
  const diff = keyword.previousRank - keyword.rank
  if (diff > 0) return <span className="change up">▲{diff}</span>
  if (diff < 0) return <span className="change down">▼{-diff}</span>
  return <span className="change same">-</span>
}

function Gain({ keyword }: { keyword: TopicKeyword }) {
  if (keyword.previousRepos == null) return null
  const diff = keyword.repos - keyword.previousRepos
  if (diff > 0) return <span className="gained">+{diff}</span>
  if (diff < 0) return <span className="keywords-loss">{diff}</span>
  return null
}

/**
 * 이번 주 상위 리포에 많이 붙은 토픽 순위.
 * 접혀 있을 때는 한 줄에서 순위가 하나씩 넘어가고, 펼치면 전체 순위가 보인다.
 */
function Keywords({ keywords, onSearch, defaultOpen = false }: Props) {
  const { t } = useT()
  const [open, setOpen] = useState(defaultOpen)
  const [index, setIndex] = useState(0)
  // 마지막 줄 다음에 첫 줄을 한 번 더 두고, 거기까지 넘어간 뒤 소리 없이 처음으로 돌아가서 끊김 없이 돈다.
  const [jump, setJump] = useState(false)

  useEffect(() => {
    if (open || keywords.length < 2) return
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
    const timer = setInterval(() => {
      setJump(false)
      setIndex((i) => i + 1)
    }, ROLL_MS)
    return () => clearInterval(timer)
  }, [open, keywords.length])

  if (keywords.length === 0) return null
  const most = keywords[0].repos

  function onRolled() {
    if (index < keywords.length) return
    setJump(true)
    setIndex(0)
  }

  return (
    <section className={open ? 'keywords open' : 'keywords'} title={t('keywords.desc')}>
      <button type="button" className="keywords-bar" aria-expanded={open} onClick={() => setOpen(!open)}>
        <span className="keywords-title">{t('keywords.title')}</span>
        {!open && (
          <span className="keywords-window">
            <span
              className={jump ? 'keywords-roll jump' : 'keywords-roll'}
              style={{ transform: `translateY(${-index * 100}%)` }}
              onTransitionEnd={onRolled}
            >
              {[...keywords, keywords[0]].map((k, i) => (
                <span key={i} className="keywords-line" style={{ top: `${i * 100}%` }}>
                  <span className={k.rank <= 3 ? 'keywords-rank top' : 'keywords-rank'}>{k.rank}</span>
                  <span className="keywords-name">{k.name}</span>
                  <Movement keyword={k} />
                </span>
              ))}
            </span>
          </span>
        )}
        <span className="keywords-chevron" aria-hidden="true">
          {open ? '▴' : '▾'}
        </span>
      </button>
      {open && (
        <ol className="keywords-list">
          {keywords.map((k, i) => (
            <li key={k.name} className="keywords-row" style={{ animationDelay: `${i * 40}ms` }}>
              <span className={k.rank <= 3 ? 'keywords-rank top' : 'keywords-rank'}>{k.rank}</span>
              <button type="button" className="keywords-name link" onClick={() => onSearch(k.name)}>
                {k.name}
              </button>
              <span className="keywords-meter" aria-hidden="true">
                <span style={{ width: `${Math.round((k.repos / most) * 100)}%`, animationDelay: `${i * 40}ms` }} />
              </span>
              <span className="keywords-count">
                {t('topics.repos', { count: k.repos })} <Gain keyword={k} />
              </span>
              <span className="keywords-move">
                <Movement keyword={k} />
              </span>
            </li>
          ))}
        </ol>
      )}
    </section>
  )
}

export default Keywords
