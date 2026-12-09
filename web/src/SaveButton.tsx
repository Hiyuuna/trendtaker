import { toggleSaved, useSaved } from './saved'
import { useT } from './i18n'

// 리포를 관심 목록에 담거나 뺀다. GitHub에는 아무 흔적도 남지 않는다.
function SaveButton({ fullName }: { fullName: string }) {
  const { t } = useT()
  const saved = useSaved()
  const on = saved.some((s) => s.toLowerCase() === fullName.toLowerCase())
  return (
    <button
      type="button"
      className={on ? 'save-btn on' : 'save-btn'}
      aria-pressed={on}
      title={on ? t('saved.remove') : t('saved.add')}
      aria-label={on ? t('saved.remove') : t('saved.add')}
      onClick={() => toggleSaved(fullName)}
    >
      {on ? '♥' : '♡'}
    </button>
  )
}

export default SaveButton
