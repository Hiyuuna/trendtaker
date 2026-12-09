import { useState, type FormEvent } from 'react'
import {
  AuthError,
  changePassword,
  deleteAccount,
  listSessions,
  login,
  logout,
  revokeOtherSessions,
  revokeSession,
  signup,
  useAccount,
  type DeviceSession,
} from './account'
import { useT, type Key } from './i18n'

const ERROR_KEYS: Record<string, Key> = {
  invalid_username: 'account.error.username',
  username_taken: 'account.error.taken',
  invalid_credentials: 'account.error.credentials',
  too_many_attempts: 'account.error.tooMany',
  too_short: 'account.error.tooShort',
  too_long: 'account.error.tooLong',
  contains_username: 'account.error.containsUsername',
  too_simple: 'account.error.tooSimple',
  common: 'account.error.common',
  same_password: 'account.error.samePassword',
}

function day(iso: string | null) {
  return iso ? iso.slice(0, 10).replaceAll('-', '.') : '-'
}

function Account() {
  const { t } = useT()
  const account = useAccount()
  const [mode, setMode] = useState<'login' | 'signup'>('login')
  const [open, setOpen] = useState(false)
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [deletePassword, setDeletePassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [notice, setNotice] = useState<string | null>(null)
  const [sessions, setSessions] = useState<DeviceSession[] | null>(null)

  if (account.status === 'loading' || account.status === 'unavailable') return null

  const confirmMerge = (count: number) => window.confirm(t('account.merge', { count }))

  function message(e: unknown) {
    if (e instanceof AuthError) {
      const key = ERROR_KEYS[e.detail ?? ''] ?? ERROR_KEYS[e.code]
      if (key) return t(key, { min: account.status === 'loggedOut' ? account.passwordMinLength : 15 })
    }
    return t('account.error.generic')
  }

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      if (mode === 'login') await login(username, password, confirmMerge)
      else await signup(username, password, confirmMerge)
      setPassword('')
      setOpen(false)
    } catch (err) {
      setError(message(err))
    } finally {
      setBusy(false)
    }
  }

  async function run(action: () => Promise<void>, done?: string) {
    setBusy(true)
    setError(null)
    setNotice(null)
    try {
      await action()
      if (done) setNotice(done)
    } catch (err) {
      setError(message(err))
    } finally {
      setBusy(false)
    }
  }

  async function submitPasswordChange(e: FormEvent) {
    e.preventDefault()
    await run(async () => {
      await changePassword(currentPassword, newPassword)
      setCurrentPassword('')
      setNewPassword('')
      setSessions(null)
    }, t('account.passwordChanged'))
  }

  const loadSessions = () => run(async () => setSessions(await listSessions()))

  async function remove(e: FormEvent) {
    e.preventDefault()
    if (!window.confirm(t('account.deleteConfirm'))) return
    setBusy(true)
    setError(null)
    try {
      await deleteAccount(deletePassword)
      setDeletePassword('')
    } catch (err) {
      setError(message(err))
    } finally {
      setBusy(false)
    }
  }

  if (account.status === 'loggedIn') {
    return (
      <section className="account">
        <p className="account-line">
          {t('account.loggedIn', { name: account.username })}
          <button type="button" className="sort" onClick={() => void logout()} disabled={busy}>
            {t('account.logout')}
          </button>
        </p>
        <details className="account-delete">
          <summary>{t('account.changePassword')}</summary>
          <form onSubmit={submitPasswordChange}>
            <input
              type="password"
              autoComplete="current-password"
              value={currentPassword}
              onChange={(e) => setCurrentPassword(e.target.value)}
              aria-label={t('account.currentPassword')}
              placeholder={t('account.currentPassword')}
              required
            />
            <input
              type="password"
              autoComplete="new-password"
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
              aria-label={t('account.newPassword')}
              placeholder={t('account.newPassword')}
              required
            />
            <p className="saved-note">{t('account.changePasswordNote', { min: account.passwordMinLength })}</p>
            <button type="submit" className="sort" disabled={busy}>
              {t('account.changePassword')}
            </button>
          </form>
        </details>
        <details
          className="account-delete"
          onToggle={(e) => {
            if ((e.currentTarget as HTMLDetailsElement).open && sessions === null) void loadSessions()
          }}
        >
          <summary>{t('account.devices')}</summary>
          <p className="saved-note">{t('account.devicesNote')}</p>
          {sessions && (
            <ul className="account-sessions">
              {sessions.map((s) => (
                <li key={s.id}>
                  {t('account.deviceLine', { created: day(s.createdAt), used: day(s.lastUsedAt ?? s.createdAt) })}
                  {s.current ? (
                    <strong> {t('account.thisDevice')}</strong>
                  ) : (
                    <button
                      type="button"
                      className="sort"
                      disabled={busy}
                      onClick={() => void run(async () => {
                        await revokeSession(s.id)
                        setSessions(await listSessions())
                      })}
                    >
                      {t('account.logout')}
                    </button>
                  )}
                </li>
              ))}
            </ul>
          )}
          {sessions && sessions.length > 1 && (
            <button
              type="button"
              className="sort"
              disabled={busy}
              onClick={() => void run(async () => {
                await revokeOtherSessions()
                setSessions(await listSessions())
              }, t('account.othersLoggedOut'))}
            >
              {t('account.logoutOthers')}
            </button>
          )}
        </details>
        <details className="account-delete">
          <summary>{t('account.delete')}</summary>
          <form onSubmit={remove}>
            <p className="saved-note">{t('account.deleteNote')}</p>
            <input
              type="password"
              autoComplete="current-password"
              value={deletePassword}
              onChange={(e) => setDeletePassword(e.target.value)}
              aria-label={t('account.password')}
              placeholder={t('account.password')}
              required
            />
            <button type="submit" className="sort" disabled={busy}>
              {t('account.deleteButton')}
            </button>
          </form>
        </details>
        {notice && <p className="saved-note">{notice}</p>}
        {error && <p className="message">{error}</p>}
      </section>
    )
  }

  return (
    <section className="account">
      <p className="account-line">
        {t('account.pitch')}
        {!open && (
          <button type="button" className="sort" onClick={() => setOpen(true)}>
            {t('account.open')}
          </button>
        )}
      </p>
      {open && (
        <form className="account-form" onSubmit={submit}>
          <div className="sorts" role="group">
            <button type="button" className={mode === 'login' ? 'sort active' : 'sort'} onClick={() => setMode('login')}>
              {t('account.login')}
            </button>
            <button type="button" className={mode === 'signup' ? 'sort active' : 'sort'} onClick={() => setMode('signup')}>
              {t('account.signup')}
            </button>
          </div>
          <input
            type="text"
            autoComplete="username"
            autoCapitalize="none"
            spellCheck={false}
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            aria-label={t('account.username')}
            placeholder={t('account.username')}
            required
          />
          <input
            type="password"
            autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            aria-label={t('account.password')}
            placeholder={t('account.password')}
            required
          />
          {mode === 'signup' && (
            <p className="saved-note">{t('account.signupNote', { min: account.passwordMinLength })}</p>
          )}
          <button type="submit" className="sort active" disabled={busy}>
            {mode === 'login' ? t('account.login') : t('account.signup')}
          </button>
          {error && <p className="message">{error}</p>}
        </form>
      )}
    </section>
  )
}

export default Account
