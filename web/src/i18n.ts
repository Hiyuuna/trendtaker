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
  'footer.online': { ko: '지금 {count}명이 보고 있어요', en: '{count} people viewing now' },
  'footer.onlineMembers': { ko: '그중 회원 {count}명', en: 'including {count} members' },
  'community.notices': { ko: '공지', en: 'Notices' },
  'community.noNotices': { ko: '아직 공지가 없어요.', en: 'No notices yet.' },
  'community.send': { ko: '건의, 제보, 질문 보내기', en: 'Send feedback or a question' },
  'community.kind': { ko: '종류', en: 'Type' },
  'community.kind.suggestion': { ko: '건의', en: 'Suggestion' },
  'community.kind.bug': { ko: '버그 제보', en: 'Bug report' },
  'community.kind.repo': { ko: '리포 관련', en: 'About a repo' },
  'community.kind.question': { ko: '질문', en: 'Question' },
  'community.placeholder': { ko: '5자 이상, 1000자까지 쓸 수 있어요.', en: 'Between 5 and 1000 characters.' },
  'community.publicOk': { ko: '답변이 달리면 이 글과 답변을 모두가 볼 수 있게 공개해도 돼요', en: 'When answered, this message and the answer may be shown to everyone' },
  'community.privacy': {
    ko: '보낸 글은 운영자만 봐요. IP나 기기 정보는 저장하지 않아요. 로그인했으면 내가 보낸 글과 답변을 여기서 볼 수 있어요.',
    en: 'Only the operator reads messages. No IP or device details are stored. Logged-in users can see their messages and answers here.',
  },
  'community.submit': { ko: '보내기', en: 'Send' },
  'community.sent': { ko: '보냈어요. 고마워요!', en: 'Sent. Thank you!' },
  'community.invalid': { ko: '내용을 다시 확인해 주세요.', en: 'Please check what you entered.' },
  'community.tooMany': { ko: '오늘은 더 보낼 수 없어요. 내일 다시 보내 주세요.', en: 'You have reached today\'s limit. Please try again tomorrow.' },
  'community.repoTitle': { ko: '수집해 줬으면 하는 리포', en: 'Suggest a repo to track' },
  'community.repoNote': {
    ko: 'GitHub 리포 이름(owner/name)이나 주소를 넣어 주세요. 운영자가 확인하면 다음 수집부터 다른 리포와 같은 기준(별 증가)으로 순위에 올라요.',
    en: 'Enter a GitHub repo (owner/name) or URL. Once approved, it is ranked by the same rule as every other repo (star gains).',
  },
  'community.repoSubmit': { ko: '제보하기', en: 'Suggest' },
  'community.requested': { ko: '제보했어요. 지금까지 {count}명이 제보했어요.', en: 'Suggested. {count} people have suggested it so far.' },
  'community.alreadyTracked': { ko: '이미 수집하고 있는 리포예요.', en: 'This repo is already tracked.' },
  'community.notFound': { ko: 'GitHub에서 찾을 수 없는 리포예요.', en: 'That repo was not found on GitHub.' },
  'community.tryLater': { ko: '지금은 확인할 수 없어요. 잠시 뒤에 다시 해 주세요.', en: 'Cannot check right now. Please try again later.' },
  'community.error': { ko: '잠시 문제가 생겼어요. 다시 해 주세요.', en: 'Something went wrong. Please try again.' },
  'community.mine': { ko: '내가 보낸 글', en: 'My messages' },
  'community.waiting': { ko: '아직 답변이 없어요.', en: 'No answer yet.' },
  'community.qna': { ko: 'Q&A', en: 'Q&A' },
  'community.noQna': { ko: '아직 공개된 답변이 없어요.', en: 'No answered questions yet.' },
  'chart.notEnough': { ko: '아직 그래프를 그릴 만큼 수집된 날이 없습니다', en: 'Not enough collected days to draw a chart yet' },
  'chart.days': { ko: '{days}일 수집, 별', en: '{days} days collected, stars' },
  'chart.aria': { ko: '{name} 날짜별 별 개수', en: '{name} stars by date' },
  'chart.point': { ko: '{date}, 별 {stars}, 포크 {forks}', en: '{date}, {stars} stars, {forks} forks' },
  'chart.estimated': {
    ko: '점선은 직접 수집하기 전 구간({date}부터)으로, GitHub에 남은 별 누른 시각으로 추정한 값입니다',
    en: 'The dashed part ({date} onward) is before we started collecting, estimated from when GitHub users starred the repo',
  },
  rank: { ko: '{rank}위', en: '#{rank}' },
  'rank.out': { ko: '100위 밖', en: 'Not in top 100' },
  'ranks.summary': { ko: '최근 {days}일 중 {ranked}일 일간 100위 안', en: 'In the daily top 100 on {ranked} of the last {days} days' },
  'related.title': { ko: '같이 뜨는 리포, {group}', en: 'Trending together, {group}' },
  'ranks.best': { ko: '최고 {rank}위', en: 'best #{rank}' },
  'detail.aria': { ko: '{name} 상세', en: '{name} details' },
  close: { ko: '닫기', en: 'Close' },
  'section.owner': { ko: '만든 곳', en: 'Owner' },
  'section.standing': { ko: '기간별 성적', en: 'By period' },
  'owner.org': { ko: '조직', en: 'Organization' },
  'owner.user': { ko: '개인', en: 'Personal' },
  'owner.created': { ko: '만든 지 {days}일', en: '{days} days old' },
  'standing.rate': { ko: '증가율 {rate}%', en: '{rate}% growth' },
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
  'search.notTracked': {
    ko: '아직 수집하지 않은 리포일 수 있어요. 새로 뜬 리포만 자동으로 모으고, 나머지는 제보를 받아 추가해요.',
    en: "It may be a repo we don't track yet. New repos are added automatically, and others are added from suggestions.",
  },
  'search.suggest': { ko: '리포 제보하기', en: 'Suggest a repo' },
  'compare.plain': { ko: 'BM25만', en: 'BM25 only', label: true },
  'compare.plainDesc': { ko: '이름, 토픽, 설명의 글자 일치로만 순위를 매깁니다', en: 'Ranked only by text match on name, topics and description' },
  'compare.trend': { ko: 'BM25 + 별 증가량', en: 'BM25 + star gains', label: true },
  'compare.trendDesc': { ko: '글자 일치에 최근 별 증가량을 더해 순위를 매깁니다', en: 'Ranked by text match plus recent star gains' },
  'topics.change': {
    ko: '상위 100개 중 이 토픽 리포: 지난주 {previous}개, 이번 주 {current}개',
    en: 'Repos with this topic in the top 100: {previous} last week, {current} this week',
  },
  'newOnly': { ko: '신생 리포만', en: 'New repos only', label: true },
  'newOnly.hint': { ko: '만든 지 {days}일 이내', en: 'created within {days} days' },
  'owners.hot': { ko: '모스트 스타드', en: 'Most starred', label: true },
  'owners.rising': { ko: '라이징 스타', en: 'Rising stars', label: true },
  'owners.scope': { ko: '수집한 리포 기준', en: 'Among collected repos' },
  'owners.peopleOnly': { ko: '조직 빼고 보기', en: 'Hide organizations' },
  'owners.empty': { ko: '아직 순위가 없습니다', en: 'No ranking yet' },
  'owners.rowTitle': { ko: '대표 리포 {repo}, 수집한 리포 {count}개', en: 'Top repo {repo}, {count} collected repos' },
  'owners.desc': {
    ko: '수집한 리포의 별을 주인별로 더한 순위입니다. 모스트 스타드는 누적 별, 라이징 스타는 이번 주에 늘어난 별입니다',
    en: 'Stars of collected repos added up per owner. Most starred uses total stars, rising stars use stars gained this week',
  },
  'keywords.title': { ko: '이번 주 키워드', en: 'Keywords this week', label: true },
  'keywords.desc': {
    ko: '이번 주 상위 100개 리포에 많이 붙은 토픽입니다. 화살표는 지난주 순위와 비교한 변동입니다',
    en: "Topics most common among this week's top 100 repos. Arrows compare with last week's rank",
  },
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
  'pick.risingBadge': { ko: '급상승, 평소의 {ratio}배', en: 'Rising, {ratio}x the usual pace' },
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
  'view.community': { ko: '소통', en: 'Community' },
  'sub.saved': { ko: '담아 둔 리포의 오늘 소식', en: "Today's news on the repos you saved" },
  'sub.community': { ko: '공지, 건의와 제보, 답변이 달린 질문', en: 'Notices, feedback and answered questions' },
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
  'note.add': { ko: '메모', en: 'Note' },
  'note.edit': { ko: '메모 고치기', en: 'Edit note' },
  'note.placeholder': { ko: '나만 보는 메모예요. 다른 사람에게는 보이지 않아요.', en: 'Only you can see this note.' },
  'note.save': { ko: '저장', en: 'Save' },
  'note.cancel': { ko: '취소', en: 'Cancel' },
  'account.pitch': { ko: '로그인하면 담은 리포를 다른 기기에서도 볼 수 있어요. 로그인하지 않아도 모든 기능을 쓸 수 있어요.', en: 'Log in to see your saved repos on other devices. Everything works without logging in too.' },
  'account.open': { ko: '로그인, 가입', en: 'Log in or sign up' },
  'account.login': { ko: '로그인', en: 'Log in' },
  'account.signup': { ko: '가입', en: 'Sign up' },
  'account.username': { ko: '아이디', en: 'Username' },
  'account.password': { ko: '비밀번호', en: 'Password' },
  'account.signupNote': {
    ko: '이메일은 받지 않아요. 비밀번호는 {min}자 이상이면 돼요. 여러 단어로 된 문장을 추천해요. 비밀번호를 잊으면 되찾을 수 없어요.',
    en: 'No email needed. Use a password of at least {min} characters; a phrase of several words works well. A forgotten password cannot be recovered.',
  },
  'account.loggedIn': { ko: '{name}(으)로 로그인했어요. 담은 리포가 계정에 저장돼요.', en: 'Logged in as {name}. Saved repos are kept in your account.' },
  'account.logout': { ko: '로그아웃', en: 'Log out' },
  'account.merge': { ko: '이 브라우저에만 담겨 있던 리포 {count}개를 계정에 합칠까요?', en: 'Add the {count} repos saved only in this browser to your account?' },
  'account.delete': { ko: '탈퇴', en: 'Delete account' },
  'account.deleteNote': { ko: '계정과 계정에 저장된 리포 목록이 바로 지워져요. 이 브라우저에 담은 목록은 남아요.', en: 'Your account and its saved list are deleted right away. The list in this browser stays.' },
  'account.deleteButton': { ko: '비밀번호 확인하고 탈퇴', en: 'Confirm password and delete' },
  'account.deleteConfirm': { ko: '정말 탈퇴할까요? 되돌릴 수 없어요.', en: 'Delete your account? This cannot be undone.' },
  'account.error.username': { ko: '아이디는 영문 소문자, 숫자, _, - 로 3~20자예요.', en: 'Usernames are 3 to 20 lowercase letters, digits, _ or -.' },
  'account.error.taken': { ko: '이미 쓰는 아이디예요.', en: 'That username is taken.' },
  'account.error.credentials': { ko: '아이디 또는 비밀번호가 틀렸어요.', en: 'Wrong username or password.' },
  'account.error.tooMany': { ko: '시도가 너무 많아요. 잠시 뒤에 다시 해 주세요.', en: 'Too many attempts. Please try again later.' },
  'account.error.tooShort': { ko: '비밀번호는 {min}자 이상이어야 해요.', en: 'Passwords need at least {min} characters.' },
  'account.error.tooLong': { ko: '비밀번호가 너무 길어요.', en: 'That password is too long.' },
  'account.error.containsUsername': { ko: '비밀번호에 아이디를 넣을 수 없어요.', en: 'The password cannot contain the username.' },
  'account.error.tooSimple': { ko: '같은 글자가 너무 많이 반복돼요.', en: 'Too many repeated characters.' },
  'account.error.common': { ko: '너무 흔한 비밀번호예요.', en: 'That password is too common.' },
  'account.error.generic': { ko: '잠시 문제가 생겼어요. 다시 해 주세요.', en: 'Something went wrong. Please try again.' },
  'account.error.samePassword': { ko: '지금 비밀번호와 다른 비밀번호를 넣어 주세요.', en: 'Choose a password different from the current one.' },
  'account.changePassword': { ko: '비밀번호 바꾸기', en: 'Change password' },
  'account.currentPassword': { ko: '지금 비밀번호', en: 'Current password' },
  'account.newPassword': { ko: '새 비밀번호', en: 'New password' },
  'account.changePasswordNote': {
    ko: '새 비밀번호는 {min}자 이상이에요. 바꾸면 이 기기를 빼고 다른 기기는 모두 로그아웃돼요.',
    en: 'Use at least {min} characters. Other devices are logged out when you change it.',
  },
  'account.passwordChanged': { ko: '비밀번호를 바꿨어요. 다른 기기는 모두 로그아웃됐어요.', en: 'Password changed. Other devices were logged out.' },
  'account.devices': { ko: '로그인된 기기', en: 'Logged-in devices' },
  'account.devicesNote': { ko: '기기 정보는 저장하지 않아서 로그인한 날과 마지막으로 쓴 날만 보여요.', en: 'We do not store device details, so only the login date and last use are shown.' },
  'account.deviceLine': { ko: '{created} 로그인, {used} 마지막 사용', en: 'Logged in {created}, last used {used}' },
  'account.thisDevice': { ko: '(이 기기)', en: '(this device)' },
  'account.logoutOthers': { ko: '다른 기기 모두 로그아웃', en: 'Log out all other devices' },
  'account.othersLoggedOut': { ko: '다른 기기를 모두 로그아웃했어요.', en: 'Logged out all other devices.' },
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
