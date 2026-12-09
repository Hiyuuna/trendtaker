import { createContext, useContext } from 'react'

export type Lang = 'ko' | 'en' | 'bilingual'

export const LANGS: { value: Lang; label: string }[] = [
  { value: 'ko', label: 'KO' },
  { value: 'en', label: 'EN' },
  { value: 'bilingual', label: 'KO/EN' },
]

const STORAGE_KEY = 'trendtaker.lang'

// label: KO/EN 모드에서 한국어와 영어를 함께 보여 줄 짧은 말
type Entry = { ko: string; en: string; label?: boolean }

const DICT = {
  'view.day': { ko: '일간', en: 'Daily', label: true },
  'view.week': { ko: '주간', en: 'Weekly', label: true },
  'view.month': { ko: '월간', en: 'Monthly', label: true },
  'view.rising': { ko: '급상승', en: 'Rising', label: true },
  'view.topics': { ko: '트렌딩 분야', en: 'Trending topics', label: true },
  'view.search': { ko: '검색', en: 'Search', label: true },
  'sub.day': { ko: '하루 동안 별이 많이 늘어난 GitHub 리포', en: 'GitHub repos that gained the most stars in a day' },
  'sub.week': { ko: '7일 동안 별이 많이 늘어난 GitHub 리포', en: 'GitHub repos that gained the most stars in 7 days' },
  'sub.month': { ko: '30일 동안 별이 많이 늘어난 GitHub 리포', en: 'GitHub repos that gained the most stars in 30 days' },
  'sub.rising': { ko: '평소보다 3배 이상 빠르게 별이 늘어난 GitHub 리포', en: 'GitHub repos gaining stars at least 3x faster than usual' },
  'sub.topics': {
    ko: '이번 주 상위 100개 리포 중 토픽을 2개 이상 공유하는 리포 묶음',
    en: "Groups of this week's top 100 repos that share 2 or more topics",
  },
  'sub.search': { ko: '수집한 GitHub 리포를 Lucene으로 검색', en: 'Search collected GitHub repos with Lucene' },
  'sort.gained': { ko: '증가량', en: 'Gained', label: true },
  'sort.hot': { ko: '지금 뜨는', en: 'Hot', label: true },
  'sort.interest': { ko: '관심도', en: 'Interest', label: true },
  'sort.rate': { ko: '증가율', en: 'Growth', label: true },
  'sort.forks': { ko: '포크 증가', en: 'Forks', label: true },
  'sort.issues': { ko: '이슈 증가', en: 'Issues', label: true },
  watchWeight: { ko: 'Watch 1명을 별 {weight}개로 계산', en: 'One watcher counts as {weight} stars' },
  'aria.period': { ko: '기간', en: 'Period' },
  'aria.sort': { ko: '정렬', en: 'Sort' },
  'aria.language': { ko: '언어', en: 'Language' },
  'aria.displayLang': { ko: '화면 언어', en: 'Display language' },
  'theme.light': { ko: '화면 테마: 라이트', en: 'Theme: light' },
  'theme.dark': { ko: '화면 테마: 다크', en: 'Theme: dark' },
  allLanguages: { ko: '모든 언어', en: 'All languages', label: true },
  loadFailed: { ko: '불러오지 못했습니다 ({error})', en: 'Failed to load ({error})' },
  loading: { ko: '불러오는 중', en: 'Loading' },
  'empty.rising': { ko: '지금은 급상승한 리포가 없습니다', en: 'No rising repos right now' },
  'empty.language': { ko: '{language} 리포 중 순위에 오른 리포가 없습니다', en: 'No {language} repos in the ranking' },
  'empty.noData': { ko: '아직 비교할 수집 기록이 없습니다', en: 'Not enough collected data to compare yet' },
  'col.repo': { ko: '리포', en: 'Repo', label: true },
  'col.stars': { ko: '별', en: 'Stars', label: true },
  'col.gained': { ko: '증가', en: 'Gained', label: true },
  'col.usual': { ko: '평소 하루', en: 'Usual daily', label: true },
  'col.ratio': { ko: '배수', en: 'Ratio', label: true },
  'col.change': { ko: '변동', en: 'Change', label: true },
  'col.rate': { ko: '증가율', en: 'Growth', label: true },
  'col.forks': { ko: '포크 증가', en: 'Forks', label: true },
  'col.watchers': { ko: 'Watch 증가', en: 'Watchers', label: true },
  'col.issues': { ko: '이슈 증가', en: 'Issues', label: true },
  detail: { ko: '상세', en: 'Details', label: true },
  'footer.last': { ko: '마지막 수집 {time}', en: 'Last collected {time}' },
  'footer.tracked': { ko: '추적 {count}개', en: 'tracking {count}' },
  'period.partial': { ko: '현재 {days}일치', en: '{days} days so far' },
  'footer.none': { ko: '수집 기록 없음', en: 'No collection yet' },
  'footer.dataDate': { ko: '데이터 기준 {date}', en: 'Data as of {date}' },
  'footer.stale': { ko: '갱신 지연', en: 'Update delayed' },
  'chart.notEnough': { ko: '아직 그래프를 그릴 만큼 수집된 날이 없습니다', en: 'Not enough collected days to draw a chart yet' },
  'chart.days': { ko: '{days}일 수집 · 별', en: '{days} days collected · stars' },
  'chart.aria': { ko: '{name} 날짜별 별 개수', en: '{name} stars by date' },
  'chart.point': { ko: '{date} · 별 {stars} · 포크 {forks}', en: '{date} · {stars} stars · {forks} forks' },
  'chart.estimated': {
    ko: '점선은 직접 수집하기 전 구간({date}부터)으로, GitHub에 남은 별 누른 시각으로 추정한 값입니다',
    en: 'The dashed part ({date} onward) is before we started collecting, estimated from when GitHub users starred the repo',
  },
  rank: { ko: '{rank}위', en: '#{rank}' },
  'rank.out': { ko: '100위 밖', en: 'Not in top 100' },
  'ranks.summary': { ko: '최근 {days}일 중 {ranked}일 일간 100위 안', en: 'In the daily top 100 on {ranked} of the last {days} days' },
  'related.title': { ko: '같이 뜨는 리포 · {group}', en: 'Trending together · {group}' },
  'ranks.best': { ko: '최고 {rank}위', en: 'best #{rank}' },
  'detail.aria': { ko: '{name} 상세', en: '{name} details' },
  close: { ko: '닫기', en: 'Close' },
  'standing.day': { ko: '오늘', en: 'Today', label: true },
  'standing.week': { ko: '이번 주', en: 'This week', label: true },
  'standing.month': { ko: '이번 달', en: 'This month', label: true },
  'search.placeholder': { ko: '리포 이름, 설명, 토픽으로 검색', en: 'Search by repo name, description or topic' },
  'search.aria': { ko: '검색어', en: 'Search query' },
  'search.button': { ko: '검색', en: 'Search', label: true },
  'search.compare': { ko: '랭킹 비교', en: 'Compare rankings', label: true },
  'search.failed': { ko: '검색하지 못했습니다 ({error})', en: 'Search failed ({error})' },
  'search.loading': { ko: '검색 중', en: 'Searching' },
  'search.empty': { ko: '"{query}"에 맞는 리포가 없습니다', en: 'No repos match "{query}"' },
  'compare.plain': { ko: 'BM25만', en: 'BM25 only', label: true },
  'compare.plainDesc': { ko: '이름·토픽·설명의 글자 일치로만 순위를 매깁니다', en: 'Ranked only by text match on name, topics and description' },
  'compare.trend': { ko: 'BM25 + 별 증가량', en: 'BM25 + star gains', label: true },
  'compare.trendDesc': { ko: '글자 일치에 최근 별 증가량을 더해 순위를 매깁니다', en: 'Ranked by text match plus recent star gains' },
  'topics.change': {
    ko: '상위 100개 중 이 토픽 리포: 지난주 {previous}개, 이번 주 {current}개',
    en: 'Repos with this topic in the top 100: {previous} last week, {current} this week',
  },
  'newOnly': { ko: '신생 리포만', en: 'New repos only', label: true },
  'langRank.title': { ko: '언어 순위', en: 'Language ranking' },
  'langRank.desc': { ko: '이번 주 트렌딩 리포 수로 매긴 언어 순위 (지난주 대비)', en: "Languages ranked by this week's trending repos (vs last week)" },
  'langRank.change': {
    ko: '상위 100개 중 이 언어 리포: 지난주 {previous}개, 이번 주 {current}개',
    en: 'Repos in this language in the top 100: {previous} last week, {current} this week',
  },
  'topics.empty': { ko: '이번 주에는 함께 묶이는 분야가 없습니다', en: 'No topic groups this week' },
  'topics.repos': { ko: '리포 {count}개', en: '{count} repos' },
  'view.pick': { ko: '리포 하나 구경하기', en: 'Repo of the day', label: true },
  'sub.pick': { ko: '수집한 숫자로 매일 리포 하나를 골라 보여 줍니다', en: 'One repo a day, picked from the collected numbers' },
  'pick.empty': { ko: '아직 고른 리포가 없습니다', en: 'No repo picked yet' },
  'pick.header': { ko: '오늘의 리포', en: 'Repo of the day' },
  'pick.risingBadge': { ko: '급상승 · 평소의 {ratio}배', en: 'Rising · {ratio}x the usual pace' },
  'pick.dailyBadge': { ko: '하루 별 증가 {rank}위', en: '#{rank} in daily star gains' },
  'pick.today': { ko: '오늘은', en: 'Today:' },
  'pick.risingTeaser': { ko: '평소의 {ratio}배로 급상승 중', en: 'rising {ratio}x faster than usual' },
  'pick.dailyTeaser': { ko: '하루 별 증가 {rank}위', en: '#{rank} in daily star gains' },
  'pick.age': { ko: '만든 지 {days}일', en: '{days} days old' },
  'pick.totalStars': { ko: '누적 별 {count}', en: '{count} stars total' },
  'pick.stat.stars': { ko: '별 증가량', en: 'Stars gained' },
  'pick.stat.forks': { ko: '포크 증가량', en: 'Forks gained' },
  'pick.stat.prs': { ko: '열린 PR', en: 'Open PRs' },
  'pick.stat.sponsors': { ko: '후원자', en: 'Sponsors' },
  'pick.issues': { ko: '이슈 {count}', en: '{count} issues' },
  'pick.none': { ko: '아직 없음', en: 'None yet' },
  'pick.github': { ko: '깃허브에서 보기', en: 'View on GitHub' },
  'pick.history': { ko: '상세 기록', en: 'History' },
  'pick.markSeen': { ko: '봤어요', en: 'Mark as seen' },
  'pick.seen': { ko: '봤음', en: 'Seen' },
  'pick.noDesc': { ko: '설명이 없습니다', en: 'No description' },
  'pick.past': { ko: '지난 리포', en: 'Earlier picks' },
  'view.saved': { ko: '관심 리포', en: 'Saved', label: true },
  'sub.saved': { ko: '담아 둔 리포의 오늘 소식', en: "Today's news on the repos you saved" },
  'saved.add': { ko: '관심 리포에 담기', en: 'Save' },
  'saved.remove': { ko: '관심 리포에서 빼기', en: 'Remove from saved' },
  'saved.note': {
    ko: '담은 목록은 이 브라우저에만 저장되고 GitHub에는 아무 흔적도 남지 않아요. 다른 기기에서는 링크로 옮겨 주세요.',
    en: 'Your saved list stays in this browser and leaves no trace on GitHub. Use the link to move it to another device.',
  },
  'saved.empty': { ko: '아직 담은 리포가 없어요. 순위나 검색에서 ♡를 눌러 담아 보세요.', en: 'Nothing saved yet. Tap ♡ in the rankings or search to save a repo.' },
  'saved.date': { ko: '{date} 수집 기준', en: 'As of {date}' },
  'saved.day': { ko: '하루 {value}', en: '{value} today' },
  'saved.week': { ko: '7일 {value}', en: '{value} in 7 days' },
  'saved.rank': { ko: '오늘 {rank}위', en: '#{rank} today' },
  'saved.untracked': { ko: '아직 수집하지 않는 리포라 소식이 없어요.', en: 'Not collected yet, so there is no news.' },
  'saved.copyLink': { ko: '다른 기기로 옮길 링크 복사', en: 'Copy link for another device' },
  'saved.copied': { ko: '복사했어요', en: 'Copied' },
  'saved.copyPrompt': { ko: '이 링크를 복사하세요', en: 'Copy this link' },
  'saved.clear': { ko: '전체 삭제', en: 'Clear all' },
  'saved.clearConfirm': { ko: '담은 리포를 모두 지울까요?', en: 'Remove all saved repos?' },
  'saved.imported': { ko: '링크에서 {count}개를 담았어요', en: 'Added {count} repos from the link' },
  'saved.summary': { ko: '담은 리포 {count}개 중 {ranked}개가 오늘 순위에 있어요', en: '{ranked} of your {count} saved repos are in today\'s ranking' },
  'saved.sortLabel': { ko: '정렬', en: 'Sort' },
  'saved.sort.saved': { ko: '담은 순', en: 'Recently saved' },
  'saved.sort.day': { ko: '오늘 많이 오른 순', en: 'Most gained today' },
  'saved.sort.week': { ko: '7일 동안 많이 오른 순', en: 'Most gained in 7 days' },
} satisfies Record<string, Entry>

export type Key = keyof typeof DICT

type Vars = Record<string, string | number>

export function translate(lang: Lang, key: Key, vars?: Vars) {
  const entry: Entry = DICT[key]
  const text = lang === 'en' ? entry.en : lang === 'bilingual' && entry.label ? `${entry.ko} ${entry.en}` : entry.ko
  if (!vars) return text
  return text.replace(/\{(\w+)\}/g, (match, name: string) => (name in vars ? String(vars[name]) : match))
}

export function initialLang(): Lang {
  try {
    const saved = localStorage.getItem(STORAGE_KEY)
    if (saved === 'ko' || saved === 'en' || saved === 'bilingual') return saved
  } catch {
    // 저장소를 못 쓰면 브라우저 언어로 정함
  }
  return navigator.language.toLowerCase().startsWith('ko') ? 'ko' : 'en'
}

export function saveLang(lang: Lang) {
  try {
    localStorage.setItem(STORAGE_KEY, lang)
  } catch {
    // 저장하지 못해도 이번 화면에는 적용됨
  }
}

export const LangContext = createContext<{ lang: Lang; setLang: (lang: Lang) => void }>({
  lang: 'ko',
  setLang: () => {},
})

export function useT() {
  const { lang, setLang } = useContext(LangContext)
  return {
    lang,
    setLang,
    locale: lang === 'en' ? 'en-US' : 'ko-KR',
    t: (key: Key, vars?: Vars) => translate(lang, key, vars),
  }
}
