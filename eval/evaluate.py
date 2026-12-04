import csv
import json
import math
import sys
from itertools import combinations
from pathlib import Path

K = 10
SYSTEMS = [("bm25", "BM25"), ("trend", "BM25 + 별 증가량")]


def dcg(grades):
    return sum((2 ** g - 1) / math.log2(i + 2) for i, g in enumerate(grades))


def ndcg_at_k(ranked, grades, k=K):
    ideal = dcg(sorted(grades.values(), reverse=True)[:k])
    if ideal == 0:
        return 0.0
    return dcg([grades.get(repo, 0) for repo in ranked[:k]]) / ideal


def reciprocal_rank(ranked, grades, k=K, threshold=1):
    for i, repo in enumerate(ranked[:k]):
        if grades.get(repo, 0) >= threshold:
            return 1 / (i + 1)
    return 0.0


def lower_median(values):
    ordered = sorted(values)
    return ordered[(len(ordered) - 1) // 2]


def read_judgments(path):
    with open(path, newline="", encoding="utf-8-sig") as f:
        return {(row["query"].strip(), row["repo"].strip()): int(row["score"]) for row in csv.DictReader(f)}


def agreement(a, b):
    keys = a.keys() & b.keys()
    if not keys:
        return None, 0
    same = sum(1 for key in keys if a[key] == b[key])
    return same / len(keys), len(keys)


def main(base):
    runs = json.loads((base / "runs.json").read_text(encoding="utf-8"))["runs"]
    pool = {(q, repo) for q, run in runs.items() for system, _ in SYSTEMS for repo in run[system]}

    judges = {p.stem: read_judgments(p) for p in sorted((base / "judgments").glob("*.csv"))}
    human = judges.pop("human", {})
    if not judges:
        sys.exit("judgments/ 폴더에 채점 파일이 없습니다")

    for name, labels in judges.items():
        missing = pool - labels.keys()
        if missing:
            sys.exit(f"{name}: 채점이 빠진 줄 {len(missing)}개, 예: {sorted(missing)[:3]}")

    final = {key: lower_median([labels[key] for labels in judges.values()]) for key in pool}

    print(f"## 채점자 일치도\n")
    print("| 비교 | 일치 | 줄 수 |\n|---|---:|---:|")
    for a, b in combinations(judges, 2):
        rate, n = agreement(judges[a], judges[b])
        print(f"| {a} - {b} | {rate:.0%} | {n} |")
    if human:
        rate, n = agreement(final, human)
        print(f"| 최종(AI 중앙값) - human | {rate:.0%} | {n} |")

    print(f"\n## 검색어별 점수\n")
    header = " | ".join(f"{label} nDCG@{K} | {label} MRR@{K}" for _, label in SYSTEMS)
    print(f"| 검색어 | {header} |")
    print("|---|" + "---:|" * (len(SYSTEMS) * 2))
    totals = {system: [0.0, 0.0] for system, _ in SYSTEMS}
    for q, run in runs.items():
        grades = {repo: g for (query, repo), g in final.items() if query == q}
        cells = []
        for system, _ in SYSTEMS:
            n, r = ndcg_at_k(run[system], grades), reciprocal_rank(run[system], grades)
            totals[system][0] += n
            totals[system][1] += r
            cells += [f"{n:.3f}", f"{r:.3f}"]
        print(f"| {q} | " + " | ".join(cells) + " |")

    count = len(runs)
    print(f"\n## 평균 ({count}개 검색어)\n")
    print(f"| 방식 | nDCG@{K} | MRR@{K} |\n|---|---:|---:|")
    for system, label in SYSTEMS:
        n, r = totals[system]
        print(f"| {label} | {n / count:.3f} | {r / count:.3f} |")


if __name__ == "__main__":
    main(Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).parent)
