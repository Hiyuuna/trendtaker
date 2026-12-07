import { useEffect, useState, type ReactNode } from 'react'
import { LangContext, initialLang, saveLang, type Lang } from './i18n'

function LangProvider({ children }: { children: ReactNode }) {
  const [lang, setLang] = useState<Lang>(initialLang)

  useEffect(() => {
    document.documentElement.lang = lang === 'en' ? 'en' : 'ko'
    saveLang(lang)
  }, [lang])

  return <LangContext.Provider value={{ lang, setLang }}>{children}</LangContext.Provider>
}

export default LangProvider
