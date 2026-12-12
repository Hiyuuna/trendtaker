import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useAccount } from './account'
import { useT, type Key } from './i18n'

type Notice = { id: number; title: string; body: string; publishedAt: string }
type QnaItem = { id: number; kind: string; body: string; answer: string; answeredAt: string }
type MyFeedback = { id: number; kind: string; body: string; publicOk: boolean; createdAt: string; answer: string | null }

const KINDS = ['suggestion', 'bug', 'repo', 'question'] as const

const RESULT_KEYS: Record<string, Key> = {
  saved: 'community.sent',
  invalid: 'community.invalid',
  too_many: 'community.tooMany',
  requested: 'community.requested',
  already_tracked: 'community.alreadyTracked',
  not_found: 'community.notFound',
  try_later: 'community.tryLater',
}

const day = (iso: string) => iso.slice(0, 10).replaceAll('-', '.')

async function post(path: string, body: unknown) {
  const response = await fetch(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
    cache: 'no-store',
  })
  let parsed: { result?: string; requesters?: number } = {}
  try {
    parsed = (await response.json()) as typeof parsed
  } catch {
    // 본문 없음
  }
  return parsed
}

// 공지와 Q&A는 읽기만 하고, 건의와 리포 제보는 보내기만 한다. 공지 쓰기와 답변은 운영자가 서버 안에서만 한다.
// 글은 모두 글자 그대로 보여 준다(React가 HTML로 해석하지 않음).
// focusRepo: 검색 결과가 없어서 넘어왔을 때 제보 칸으로 바로 이동한다.
function Community({ initialRepo = '', focusRepo = false }: { initialRepo?: string; focusRepo?: boolean }) {
  const { t } = useT()
  const account = useAccount()
  const [notices, setNotices] = useState<Notice[] | null>(null)
  const [qna, setQna] = useState<QnaItem[] | null>(null)
  const [mine, setMine] = useState<MyFeedback[] | null>(null)
  const [kind, setKind] = useState<(typeof KINDS)[number]>('suggestion')
  const [body, setBody] = useState('')
  const [publicOk, setPublicOk] = useState(false)
  const [repo, setRepo] = useState(initialRepo)
  const repoInput = useRef<HTMLInputElement>(null)
  useEffect(() => {
    if (!focusRepo) return
    repoInput.current?.scrollIntoView({ block: 'center' })
    repoInput.current?.focus({ preventScroll: true })
  }, [focusRepo])
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let cancelled = false
    fetch('/notices')
      .then((r) => (r.ok ? (r.json() as Promise<Notice[]>) : []))
      .then((list) => !cancelled && setNotices(list))
      .catch(() => !cancelled && setNotices([]))
    fetch('/qna')
      .then((r) => (r.ok ? (r.json() as Promise<QnaItem[]>) : []))
      .then((list) => !cancelled && setQna(list))
      .catch(() => !cancelled && setQna([]))
    return () => {
      cancelled = true
    }
  }, [])

  const loggedIn = account.status === 'loggedIn'
  useEffect(() => {
    if (!loggedIn) return
    let cancelled = false
    fetch('/me/feedback', { cache: 'no-store' })
      .then((r) => (r.ok ? (r.json() as Promise<MyFeedback[]>) : null))
      .then((list) => !cancelled && setMine(list))
      .catch(() => undefined)
    return () => {
      cancelled = true
    }
  }, [loggedIn])

  function show(result?: string, requesters?: number) {
    const key = (result && RESULT_KEYS[result]) || 'community.error'
    setMessage(t(key, { count: requesters ?? 1 }))
  }

  async function sendFeedback(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    const res = await post('/feedback', { kind, body, publicOk })
    show(res.result)
    if (res.result === 'saved') {
      setBody('')
      setPublicOk(false)
    }
    setBusy(false)
  }

  async function sendRepo(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    const res = await post('/repo-requests', { fullName: repo })
    show(res.result, res.requesters)
    if (res.result === 'requested' || res.result === 'already_tracked') setRepo('')
    setBusy(false)
  }

  return (
    <section className="community">
      <h2 className="community-title">{t('community.notices')}</h2>
      {notices && notices.length === 0 && <p className="message">{t('community.noNotices')}</p>}
      {notices?.map((n) => (
        <article key={n.id} className="community-item">
          <strong>{n.title}</strong> <span className="community-date">{day(n.publishedAt)}</span>
          <p className="community-body">{n.body}</p>
        </article>
      ))}

      <h2 className="community-title">{t('community.send')}</h2>
      <form className="community-form" onSubmit={sendFeedback}>
        <select value={kind} onChange={(e) => setKind(e.target.value as (typeof KINDS)[number])} aria-label={t('community.kind')}>
          {KINDS.map((k) => (
            <option key={k} value={k}>
              {t(`community.kind.${k}`)}
            </option>
          ))}
        </select>
        <textarea
          value={body}
          onChange={(e) => setBody(e.target.value)}
          maxLength={1000}
          rows={4}
          placeholder={t('community.placeholder')}
          aria-label={t('community.send')}
          required
        />
        <label className="community-check">
          <input type="checkbox" checked={publicOk} onChange={(e) => setPublicOk(e.target.checked)} />
          {t('community.publicOk')}
        </label>
        <p className="saved-note">{t('community.privacy')}</p>
        <button type="submit" className="sort active" disabled={busy}>
          {t('community.submit')}
        </button>
      </form>

      <h2 className="community-title">{t('community.repoTitle')}</h2>
      <form className="community-form" onSubmit={sendRepo}>
        <input ref={repoInput} value={repo} onChange={(e) => setRepo(e.target.value)} placeholder="owner/name" aria-label={t('community.repoTitle')} required />
        <p className="saved-note">{t('community.repoNote')}</p>
        <button type="submit" className="sort" disabled={busy}>
          {t('community.repoSubmit')}
        </button>
      </form>

      {message && <p className="message">{message}</p>}

      {mine && mine.length > 0 && (
        <>
          <h2 className="community-title">{t('community.mine')}</h2>
          {mine.map((f) => (
            <article key={f.id} className="community-item">
              <span className="community-date">
                {day(f.createdAt)}, {t(`community.kind.${f.kind as (typeof KINDS)[number]}`)}
              </span>
              <p className="community-body">{f.body}</p>
              <p className="community-answer">{f.answer ?? t('community.waiting')}</p>
            </article>
          ))}
        </>
      )}

      <h2 className="community-title">{t('community.qna')}</h2>
      {qna && qna.length === 0 && <p className="message">{t('community.noQna')}</p>}
      {qna?.map((q) => (
        <article key={q.id} className="community-item">
          <span className="community-date">
            {day(q.answeredAt)}, {t(`community.kind.${q.kind as (typeof KINDS)[number]}`)}
          </span>
          <p className="community-body">{q.body}</p>
          <p className="community-answer">{q.answer}</p>
        </article>
      ))}
    </section>
  )
}

export default Community
