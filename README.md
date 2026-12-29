# trendtaker

[![ci](https://github.com/Hiyuuna/trendtaker/actions/workflows/ci.yml/badge.svg)](https://github.com/Hiyuuna/trendtaker/actions/workflows/ci.yml)
[![release](https://img.shields.io/github/v/tag/Hiyuuna/trendtaker?label=release&color=38d9a9)](CHANGELOG.md)
[![site](https://img.shields.io/website?url=https%3A%2F%2Ftrendtaker.dev&label=trendtaker.dev)](https://trendtaker.dev)
[![OpenSSF Scorecard](https://api.scorecard.dev/projects/github.com/Hiyuuna/trendtaker/badge)](https://scorecard.dev/viewer/?uri=github.com/Hiyuuna/trendtaker)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.2-6DB33F?logo=springboot&logoColor=white)
![Java](https://img.shields.io/badge/Java-21-E76F00?logo=openjdk&logoColor=white)

Tracks GitHub repository metrics day by day to find what is trending.

Instead of scraping the trending page, it collects stars, forks and
open issues through the GitHub REST API and compares daily snapshots.

GitHub 리포 지표 기반 일간 트렌드 추적기  
매일 stars 증가량으로 뽑은 GitHub 트렌딩을 알려드립니다.

<img src="web/public/favicon.svg" alt="" height="18" align="center"> [trendtaker.dev](https://trendtaker.dev) (Korean, English)  
<img src="docs/images/app-icon.png" alt="" height="18" align="center"> [macOS app](https://apps.apple.com/kr/app/trendtaker/id6844363019?mt=12) (Mac App Store, free, macOS 12 or later)

AI 요약 기능이 추가되었습니다.

<img alt="trendtaker 웹 화면" src="docs/images/web-1220-ai.png">

<img alt="trendtaker 수집 현황 화면" src="docs/images/data-1213.png">

## 기능

- 오늘의 리포: 하루 세 개, 6시간마다 하나씩 공개
- 일간, 주간, 월간 순위 (새 리포만, 언어별 보기)
- AI 요약: 일간 상위 리포마다 오늘 왜 떴는지 한두 문장 요약
- 급상승: 갑자기 별이 몰린 리포
- 이번 주 키워드와 별을 많이 받은 계정 순위
- 트렌딩 분야: 이번 주 상위 100개를 토픽별로 묶어서 보기
- 검색
- 리포 상세: 순위 변화, 별 그래프, 같이 뜨는 리포
- 관심 리포: GitHub에 별 안 남기고 담아 두기
- 소통: 건의, 질문, 리포 제보
- 수집 현황(data): 추적 리포 수 추이, 언어 비율, 매일 신규, 수집 소요 시간, 수집 기록
- 폰, 다크 모드, 영어 지원

## macOS app

메뉴바에서 오늘의 순위를 바로 볼 수 있습니다.

- 메뉴바에 상위 5개 표시
- 담아 둔 리포의 순위 변화
- 담아 둔 리포가 100위 안에 들거나 크게 오르면 알림
- 관심 언어나 키워드에 맞는 새 리포 알림
- 인터넷이 끊겨도 마지막으로 받은 순위 보기

## CLI

터미널에서 오늘의 리포와 순위를 바로 볼 수 있습니다. 빌드한 뒤 별명을 등록해 쓰면 편합니다.

```
./gradlew -p cli installDist
alias tt="$PWD/cli/build/install/trendtaker/bin/trendtaker"

tt                 # 오늘의 리포와 순위 상위 5개
tt trending        # 순위
tt search agent    # 검색
tt open            # 브라우저로 사이트 열기
```

## Docs

:paperclip: [검색 평가](docs/search-evaluation.md) — BM25와 별 증가량 순위를 nDCG@10·MRR로 비교한 결과  
:paperclip: [CHANGELOG](CHANGELOG.md) — 버전별 변경 내역  
:paperclip: [보안 정책](SECURITY.md) — 취약점 비공개 신고 방법

## Stack

Kotlin, Spring Boot, JPA, MySQL, Flyway, Lucene, Clikt, Ktor, Docker, GitHub Actions, Azure, Cloudflare R2, React, TypeScript, Kubernetes(실험, kind에서 확인)
