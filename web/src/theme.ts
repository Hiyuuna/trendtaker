import { useState } from 'react'

export type Theme = 'system' | 'light' | 'dark'

const STORAGE_KEY = 'trendtaker.theme'
const ORDER: Theme[] = ['system', 'light', 'dark']

export const THEME_ICON: Record<Theme, string> = { system: '◐', light: '☀', dark: '☾' }

export function initialTheme(): Theme {
  try {
    const saved = localStorage.getItem(STORAGE_KEY)
    if (saved === 'light' || saved === 'dark') return saved
  } catch {
    // 저장소를 못 쓰면 시스템 설정을 따름
  }
  return 'system'
}

// system이면 속성을 지워서 CSS의 prefers-color-scheme이 정하게 둔다.
export function applyTheme(theme: Theme) {
  const root = document.documentElement
  if (theme === 'system') delete root.dataset.theme
  else root.dataset.theme = theme
}

export function useTheme() {
  const [theme, setTheme] = useState<Theme>(initialTheme)

  function cycle() {
    const next = ORDER[(ORDER.indexOf(theme) + 1) % ORDER.length]
    setTheme(next)
    applyTheme(next)
    try {
      if (next === 'system') localStorage.removeItem(STORAGE_KEY)
      else localStorage.setItem(STORAGE_KEY, next)
    } catch {
      // 저장하지 못해도 이번 화면에는 적용됨
    }
  }

  return { theme, cycle }
}
