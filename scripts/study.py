"""Report the paired study and check the fixed-seed control against bench."""
import csv
from pathlib import Path
from statistics import mean, median
import sys

folder = Path(sys.argv[1] if len(sys.argv) > 1 else "benchmarks/study")
control = Path(sys.argv[2] if len(sys.argv) > 2 else "benchmarks/results.csv")


def rows(path):
    with path.open(encoding="utf-8") as source:
        return list(csv.DictReader(source))


cases = {r["case"]: r for r in rows(control)}
data = rows(folder / "seeds.csv")
keys = {(r["case"], int(r["seed"])) for r in data}
assert len(data) == len(keys) and keys == {(c, s) for c in cases for s in [*range(20), 42]}
for r in data:
    c = cases[r["case"]]
    if r["seed"] == "42":
        assert r["uniform_l1"] == c["random_l1"] and r["uniform_trials"] == c["trials"]
    if c["expected"] == "NO_DIFF_WITHIN_BOUNDS":
        assert r["edge_l1"] == r["uniform_l1"] == "-1"
for strategy in ("uniform", "edge"):
    hits = [r for r in data if int(r["seed"]) < 20 and int(r[strategy + "_l1"]) >= 0]
    counts = [sum(r["seed"] == str(s) for r in hits) for s in range(20)]
    print(strategy, len(hits), mean(counts), min(counts), max(counts))
    print("paired L1 medians (first hit / greedy zeroing / symbolic)",
          median(int(r[strategy + "_l1"]) for r in hits),
          median(int(r[strategy + "_zeroed_l1"]) for r in hits),
          median(int(cases[r["case"]]["l1"]) for r in hits))
ablation = rows(folder / "ablation.csv")
assert {r["case"] for r in ablation} == set(cases)
for key in ("full", "distinct", "ignore_writes", "both_disabled"):
    print(key, sum(int(r[key]) for r in ablation))
exhaustive = rows(folder / "exhaustive.csv")
print("exhaustive", len(exhaustive), "pairs")
for key in ("inputs", "partitions", "observations"):
    print(key, sum(int(r[key]) for r in exhaustive))
