// trendtaker 부하 테스트 (k6). 요청을 점점 늘려서 p99 지연과 오류율이 기준을 넘는 지점을 찾는다.
//
// 합격선: p99 500ms 미만, 오류율 0.1% 미만. 평균이 아니라 p99를 보는 이유는 느려짐이 꼬리에서 먼저 나타나기 때문이다.
//
// 어디에 대고 돌릴지:
//   - 앱 자체의 한계를 재려면 서버 안에서 앱(127.0.0.1:8080)에 바로 보낸다. Cloudflare와 Nginx를 거치면
//     Nginx의 IP당 요청 제한(초당 10개)에 먼저 걸려서 429만 잔뜩 나오고 앱 성능은 잴 수 없다.
//       docker run --rm -i --network host -e BASE_URL=http://127.0.0.1:8080 grafana/k6 run - < scripts/load-test.js
//   - 운영 DB를 쓰므로 수집 시간대는 피한다.
//   - 맥에서 로컬로 띄운 앱에 돌릴 때: k6 run -e BASE_URL=http://localhost:8080 scripts/load-test.js
//
// 결과를 파일로 남기려면 --summary-export=load-test-result.json 을 붙인다.
import http from 'k6/http'
import { check, sleep } from 'k6'

const BASE_URL = __ENV.BASE_URL
if (!BASE_URL) {
  throw new Error('BASE_URL을 정해 주세요. 예: -e BASE_URL=http://127.0.0.1:8080')
}

// 0명에서 시작해 동시 사용자를 10, 50, 100, 200명으로 늘린다. 단계마다 기준을 넘는지 본다.
const PEAK = Number(__ENV.PEAK || 200)

export const options = {
  scenarios: {
    ramp: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '1m', target: Math.round(PEAK * 0.05) },
        { duration: '2m', target: Math.round(PEAK * 0.25) },
        { duration: '2m', target: Math.round(PEAK * 0.5) },
        { duration: '2m', target: PEAK },
        { duration: '1m', target: 0 },
      ],
      gracefulRampDown: '30s',
    },
  },
  thresholds: {
    http_req_duration: ['p(99)<500'],
    http_req_failed: ['rate<0.001'],
    // 화면에서 가장 많이 부르는 순위 API는 따로 본다.
    'http_req_duration{name:trending_day}': ['p(99)<500'],
  },
  summaryTrendStats: ['avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
}

// 실제 화면이 부르는 비율을 흉내 낸다. 첫 화면은 일간 순위라 가장 많다.
const REQUESTS = [
  { weight: 35, name: 'trending_day', path: '/trending?period=day&sort=gained&limit=30' },
  { weight: 15, name: 'trending_week', path: '/trending?period=week&sort=gained&limit=30' },
  { weight: 10, name: 'rising', path: '/trending/rising?limit=30' },
  { weight: 10, name: 'picks', path: '/picks?limit=30' },
  { weight: 8, name: 'topics', path: '/trending/topics' },
  { weight: 7, name: 'languages', path: '/trending/languages/weekly' },
  { weight: 10, name: 'search', path: '/search?q=agent' },
  { weight: 5, name: 'status', path: '/status' },
]
const TOTAL = REQUESTS.reduce((sum, r) => sum + r.weight, 0)

function pick() {
  let n = Math.random() * TOTAL
  for (const r of REQUESTS) {
    n -= r.weight
    if (n < 0) return r
  }
  return REQUESTS[0]
}

export default function () {
  const r = pick()
  const res = http.get(`${BASE_URL}${r.path}`, { tags: { name: r.name } })
  check(res, { 'status 200': (x) => x.status === 200 })
  // 사람이 화면을 보는 시간. 0.5~2초.
  sleep(0.5 + Math.random() * 1.5)
}
