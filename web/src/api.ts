export type TrendItem = {
  rank: number
  fullName: string
  htmlUrl: string
  stars: number
  gained: number
  previousRank: number | null
}

export type TrendPeriod = 'day' | 'week' | 'month'

export type TrendResponse = {
  period: TrendPeriod
  from: string | null
  to: string | null
  items: TrendItem[]
  previousFrom: string | null
}

export type LastCollect = {
  status: string
  startedAt: string
  finishedAt: string | null
  discovered: number | null
  tracked: number | null
  failed: number | null
}

export type StatusResponse = {
  name: string
  version: string
  time: string
  lastCollect: LastCollect | null
}

async function get<T>(path: string): Promise<T> {
  const response = await fetch(path)
  if (!response.ok) throw new Error(`${response.status} ${response.statusText}`)
  return response.json() as Promise<T>
}

export function fetchTrending(period: TrendPeriod = 'day', limit = 30) {
  return get<TrendResponse>(`/trending?period=${period}&limit=${limit}`)
}

export function fetchStatus() {
  return get<StatusResponse>('/status')
}
