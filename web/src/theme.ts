import { useEffect, useState } from 'react'

export type Theme = 'light' | 'dark'

const STORAGE_KEY = 'trendtaker.theme'
const DARK_QUERY = '(prefers-color-scheme: dark)'

export const THEME_ICON: Record<Theme, string> = { light: '☀', dark: '☾' }

function savedTheme(): Theme | null {
  try {
    const saved = localStorage.getItem(STORAGE_KEY)
    if (saved === 'light' || saved === 'dark') return saved
  } catch {
    // 저장소를 못 쓰면 시스템 설정을 따름
  }
  return null
}

function systemTheme(): Theme {
  return window.matchMedia?.(DARK_QUERY).matches ? 'dark' : 'light'
}

// 저장한 값이 없으면 속성을 붙이지 않고 CSS의 prefers-color-scheme이 정하게 둔다.
export function applySavedTheme() {
  const saved = savedTheme()
  if (saved) document.documentElement.dataset.theme = saved
}

// 버튼은 지금 보이는 테마의 반대로 바로 바꾼다. 한 번 누르면 항상 화면이 바뀐다.
export function useTheme() {
  const [theme, setTheme] = useState<Theme>(() => savedTheme() ?? systemTheme())

  useEffect(() => {
    if (savedTheme() || !window.matchMedia) return
    const query = window.matchMedia(DARK_QUERY)
    const follow = () => {
      if (!savedTheme()) setTheme(query.matches ? 'dark' : 'light')
    }
    query.addEventListener('change', follow)
    return () => query.removeEventListener('change', follow)
  }, [])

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
