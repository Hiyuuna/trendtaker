# trendtaker

Tracks GitHub repository metrics day by day to find what is trending.

Instead of scraping the trending page, it collects stars, forks and
open issues through the GitHub REST API and compares daily snapshots.

GitHub 리포 지표 기반 일간 트렌드 추적기  
매일 stars 증가량으로 뽑은 GitHub 트렌딩을 알려드립니다.

https://trendtaker.dev

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/web-dark.png">
  <img alt="trendtaker 웹 화면" src="docs/images/web.png">
</picture>

## 기능

- 오늘의 리포: 수집한 숫자로 매일 리포 하나를 골라 보여 줌
- 기간별 순위: 오늘, 이번 주, 이번 달에 별이 가장 많이 늘어난 리포 (신생 리포만 따로 보기)
- 급상승: 평소보다 갑자기 별이 늘어난 리포
- 트렌딩 분야: 이번 주 상위 100개 중 토픽을 2개 이상 공유하는 리포 묶음과 언어 순위
- 검색: 이름, 설명이 맞는 리포 중 요즘 뜨는 리포를 위로
- 리포 상세: 기간별 순위, 별 추이 그래프, 최근 일별 순위, 같이 뜨는 리포
- 라이트, 다크 테마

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

## Stack

Kotlin, Spring Boot, JPA, MySQL, Flyway, Lucene, Clikt, Ktor, Docker, GitHub Actions, Azure, Cloudflare R2, React, TypeScript, Kubernetes(실험, kind에서 확인)
