import { useState } from 'react'

export type Theme = 'light' | 'dark'

const STORAGE_KEY = 'trendtaker.theme'

export const THEME_ICON: Record<Theme, string> = { light: '☀', dark: '☾' }

function savedTheme(): Theme | null {
  try {
    const saved = localStorage.getItem(STORAGE_KEY)
    if (saved === 'light' || saved === 'dark') return saved
  } catch {
    // 저장소를 못 쓰면 기본(다크)으로 보여 줌
  }
  return null
}

// 저장한 값이 없으면 속성을 붙이지 않는다. CSS 기본값이 다크라서 처음부터 어둡게 열리고 밝은 화면이 번쩍이지 않는다.
export function applySavedTheme() {
  const saved = savedTheme()
  if (saved) document.documentElement.dataset.theme = saved
}

// 처음엔 항상 다크로 시작하고, 버튼으로 바꾸면 그 선택을 저장해 다음에도 쓴다.
export function useTheme() {
  const [theme, setTheme] = useState<Theme>(() => savedTheme() ?? 'dark')

  function toggle() {
    const next: Theme = theme === 'dark' ? 'light' : 'dark'
    setTheme(next)
    document.documentElement.dataset.theme = next
    try {
      localStorage.setItem(STORAGE_KEY, next)
    } catch {
      // 저장하지 못해도 이번 화면에는 적용됨
    }
  }

  return { theme, toggle }
}
