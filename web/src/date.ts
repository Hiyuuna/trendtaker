// 2026-12-30 같은 날짜를 화면 언어에 맞춰 12월 30일, Dec 30으로 적는다.
export function shortDate(day: string, locale: string) {
  return new Date(day).toLocaleDateString(locale, { month: locale.startsWith('ko') ? 'long' : 'short', day: 'numeric', timeZone: 'UTC' })
}
