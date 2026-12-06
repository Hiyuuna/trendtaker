# trendtaker

Tracks GitHub repository metrics day by day to find what is trending.

Instead of scraping the trending page, it collects stars, forks and
open issues through the GitHub REST API and compares daily snapshots.

GitHub 리포 지표 기반 일간 트렌드 추적기  
매일 stars 증가량으로 뽑은 GitHub 트렌딩을 알려드립니다.

![trendtaker 웹 화면](docs/images/web.png)

## 기능

- 기간별 순위: 오늘·이번 주·이번 달에 별이 가장 많이 늘어난 리포
- 급상승: 평소보다 갑자기 별이 늘어난 리포
- 검색: 이름·설명이 맞는 리포 중 요즘 뜨는 리포를 위로
- 추이 그래프: 리포마다 별 수가 늘어난 흐름

## Docs

:paperclip: [검색 평가](docs/search-evaluation.md) — BM25와 별 증가량 순위를 nDCG@10·MRR로 비교한 결과  
:paperclip: [CHANGELOG](CHANGELOG.md) — 버전별 변경 내역

## Stack

Kotlin, Spring Boot, JPA, MySQL, Flyway, Lucene, Clikt, Ktor, Docker, GitHub Actions, Azure, Cloudflare R2, Kubernetes, React, TypeScript

## License

MIT
