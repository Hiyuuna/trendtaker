import { useState } from 'react'
import type { OwnerRank, OwnerRankResponse } from './api'
import { useT } from './i18n'

// 큰 숫자를 줄여 쓴다. 영어 화면은 k, M 단위(5.1만 → 51.2k), 그 밖에는 만, 천 단위.
const koCompact = new Intl.NumberFormat('ko-KR', { notation: 'compact', maximumFractionDigits: 1 })
const enCompact = new Intl.NumberFormat('en-US', { notation: 'compact', maximumFractionDigits: 1 })

function compact(value: number, lang: string) {
  return lang === 'en' ? enCompact.format(value).replace('K', 'k') : koCompact.format(value)
}

function OwnerList({ owners, value }: { owners: OwnerRank[]; value: (owner: OwnerRank) => string }) {
  const { t } = useT()
  if (owners.length === 0) return <p className="owners-empty">{t('owners.empty')}</p>
  return (
    <ol className="owners-list">
      {owners.map((o) => (
        <li key={o.login} className="owners-row" title={t('owners.rowTitle', { repo: o.topRepo, count: o.repos })}>
          <span className={o.rank <= 3 ? 'keywords-rank top' : 'keywords-rank'}>{o.rank}</span>
          <img
            className={o.organization ? 'owners-avatar org' : 'owners-avatar'}
            src={`https://github.com/${encodeURIComponent(o.login)}.png?size=48`}
            alt=""
            width="24"
            height="24"
            loading="lazy"
          />
          <a className="owners-name" href={o.htmlUrl} target="_blank" rel="noreferrer">
            {o.login}
          </a>
          <span className="owners-value">{value(o)}</span>
        </li>
      ))}
    </ol>
  )
}

/**
 * 수집한 리포를 주인별로 더한 순위 두 가지.
 * 라이징 스타는 이번 주에 늘어난 별, 모스트 스타드는 누적 별로 매긴다.
 */
function Owners({ data }: { data: OwnerRankResponse | null }) {
  const { t, lang } = useT()
  const [peopleOnly, setPeopleOnly] = useState(false)
  if (!data || (data.hot.length === 0 && data.rising.length === 0)) return null
  const hot = peopleOnly ? data.hotPeople : data.hot
  const rising = peopleOnly ? data.risingPeople : data.rising

  return (
    <section className="owners" title={t('owners.desc')}>
      <div className="owners-head">
        <span className="owners-scope">{t('owners.scope')}</span>
        <label className="new-only">
          <input type="checkbox" checked={peopleOnly} onChange={(e) => setPeopleOnly(e.target.checked)} />
          {t('owners.peopleOnly')}
        </label>
      </div>
      {/* 누적 별 순위는 거의 안 바뀌어서, 매주 바뀌는 라이징 스타를 위에 둔다. */}
      <h2 className="owners-title">{t('owners.rising')}</h2>
      <OwnerList owners={rising} value={(o) => `+${compact(o.gained, lang)}`} />
      <h2 className="owners-title">{t('owners.hot')}</h2>
      <OwnerList owners={hot} value={(o) => `★ ${compact(o.stars, lang)}`} />
    </section>
  )
}

export default Owners
