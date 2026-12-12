import { useEffect, useState } from 'react'
import { fetchSaved, type SavedFeedResponse, type SavedItem } from './api'
import { useT } from './i18n'
import Account from './AccountPanel'
import SaveButton from './SaveButton'
import { MAX_NOTE, clearSaved, exportLink, noteOf, setNote, useNotes, useSaved } from './saved'

const numberFormat = new Intl.NumberFormat('ko-KR')

function signed(value: number | null | undefined) {
  if (value == null) return '-'
  return value > 0 ? `+${numberFormat.format(value)}` : numberFormat.format(value)
}

type SavedSort = 'saved' | 'day' | 'week'

const SORTS: SavedSort[] = ['saved', 'day', 'week']

// 담은 순서는 서버가 받은 순서 그대로다. 증가량으로 정렬할 때는 소식이 없는 리포를 뒤로 보낸다.
function sortItems(items: SavedItem[], sort: SavedSort) {
  if (sort === 'saved') return items
  const value = (item: SavedItem) => (sort === 'day' ? item.gainedDay : item.gainedWeek)
  return [...items].sort((a, b) => (value(b) ?? Number.NEGATIVE_INFINITY) - (value(a) ?? Number.NEGATIVE_INFINITY))
}

// 담은 리포에 나만 보는 메모. 글자 그대로만 보여 주고, 다른 사람에게는 보이지 않는다.
function NoteEditor({ fullName }: { fullName: string }) {
  const { t } = useT()
  useNotes()
  const saved = noteOf(fullName)
  const [open, setOpen] = useState(false)
  const [draft, setDraft] = useState(saved)

  if (!open) {
    return (
      <div className="note">
        {saved && <p className="note-text">{saved}</p>}
        <button
          type="button"
          className="history-btn"
          onClick={() => {
            setDraft(saved)
            setOpen(true)
          }}
        >
          {saved ? t('note.edit') : t('note.add')}
        </button>
      </div>
    )
  }
  return (
    <div className="note">
      <textarea
        value={draft}
        onChange={(e) => setDraft(e.target.value)}
        maxLength={MAX_NOTE}
        rows={3}
        placeholder={t('note.placeholder')}
        aria-label={t('note.add')}
      />
      <div className="note-actions">
        <button
          type="button"
          className="note-save"
          onClick={() => {
            setNote(fullName, draft)
            setOpen(false)
          }}
        >
          {t('note.save')}
        </button>
        <button type="button" className="sort" onClick={() => setOpen(false)}>
          {t('note.cancel')}
        </button>
        <span className="note-count">
          {draft.length}/{MAX_NOTE}
        </span>
      </div>
    </div>
  )
}

function Saved({ onShowHistory }: { onShowHistory: (fullName: string) => void }) {
  const { t } = useT()
  const saved = useSaved()
  const [feed, setFeed] = useState<SavedFeedResponse | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [copied, setCopied] = useState(false)
  const [sort, setSort] = useState<SavedSort>('saved')

  useEffect(() => {
    if (saved.length === 0) return
    let cancelled = false
    fetchSaved(saved)
      .then((result) => {
        if (!cancelled) {
          setFeed(result)
          setError(null)
        }
      })
      .catch((e: Error) => {
        if (!cancelled) setError(e.message)
      })
    return () => {
      cancelled = true
    }
  }, [saved])

  async function copyLink() {
    try {
      await navigator.clipboard.writeText(exportLink())
      setCopied(true)
      setTimeout(() => setCopied(false), 2000)
    } catch {
      window.prompt(t('saved.copyPrompt'), exportLink())
    }
  }

  function clearAll() {
    if (window.confirm(t('saved.clearConfirm'))) clearSaved()
  }

  return (
    <section className="saved">
      <Account />
      <p className="saved-note">{t('saved.note')}</p>
      {saved.length === 0 && <p className="message">{t('saved.empty')}</p>}
      {error && <p className="message">{t('loadFailed', { error })}</p>}
      {saved.length > 0 && !feed && !error && <p className="message">{t('loading')}</p>}
      {saved.length > 0 && feed && (
        <>
          {feed.date && <p className="period">{t('saved.date', { date: feed.date })}</p>}
          <p className="saved-summary">
            {t('saved.summary', {
              count: feed.items.length,
              ranked: feed.items.filter((item) => item.dayRank != null).length,
            })}
          </p>
          <div className="sorts" role="group" aria-label={t('saved.sortLabel')}>
            {SORTS.map((key) => (
              <button
                key={key}
                type="button"
                className={key === sort ? 'sort active' : 'sort'}
                aria-pressed={key === sort}
                onClick={() => setSort(key)}
              >
                {t(`saved.sort.${key}`)}
              </button>
            ))}
          </div>
          <ul className="cards">
            {sortItems(feed.items, sort).map((item) => (
              <li key={item.fullName} className="card">
                <div className="card-head">
                  <a href={item.htmlUrl ?? `https://github.com/${item.fullName}`} target="_blank" rel="noreferrer" className="card-name">
                    {item.fullName}
                  </a>
                  {item.tracked && (
                    <button type="button" className="history-btn" onClick={() => onShowHistory(item.fullName)}>
                      {t('detail')}
                    </button>
                  )}
                  <SaveButton fullName={item.fullName} />
                </div>
                {item.description && <p className="card-desc">{item.description}</p>}
                <NoteEditor fullName={item.fullName} />
                {item.tracked ? (
                  <div className="card-meta">
                    {item.language && <span className="tag lang">{item.language}</span>}
                    {item.stars != null && <span className="card-stars">★ {numberFormat.format(item.stars)}</span>}
                    <span className="tag">{t('saved.day', { value: signed(item.gainedDay) })}</span>
                    <span className="tag">{t('saved.week', { value: signed(item.gainedWeek) })}</span>
                    {item.dayRank != null && <span className="tag lang">{t('saved.rank', { rank: item.dayRank })}</span>}
                  </div>
                ) : (
                  <p className="card-desc">{t('saved.untracked')}</p>
                )}
              </li>
            ))}
          </ul>
          <div className="saved-actions">
            <button type="button" className="sort" onClick={copyLink}>
              {copied ? t('saved.copied') : t('saved.copyLink')}
            </button>
            <button type="button" className="sort" onClick={clearAll}>
              {t('saved.clear')}
            </button>
          </div>
        </>
      )}
    </section>
  )
}

export default Saved
