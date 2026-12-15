"""Summarize the recorded experiment or a freshly generated CSV."""
import csv
import sys
from collections import Counter
from statistics import median

with open(sys.argv[1] if len(sys.argv) > 1 else "benchmarks/results.csv") as f:
    data = list(csv.DictReader(f))
positive = [r for r in data if r["expected"] != "NO_DIFF_WITHIN_BOUNDS"]
shared = [r for r in positive if r["random_hit"] == "true"]
print("labels", Counter(r["expected"] for r in data))
print("matches", sum(r["observed"] == r["expected"] for r in data), "/", len(data))
for group in dict.fromkeys(r["group"] for r in data):
    rows = [r for r in data if r["group"] == group]
    print(group, len(rows), sum(r["observed"] in {"RETURN","MUTATION","EXCEPTION"} for r in rows),
          sum(r["random_hit"] == "true" for r in rows))
print("Random misses", [r["case"] for r in positive if r not in shared])
print("Paired medians for", len(shared), "common hits")
for key in ["cells","random_cells","l1","random_l1","solver_ms","first_verified_ns","random_ns","trials"]:
    print(key, median(int(r[key]) for r in shared))
print("All cases")
for key in ["solver_ms","random_ns","queries","trials","replay_pairs"]:
    nums = [int(r[key]) for r in data]
    print(key, "total", sum(nums), "median", median(nums), "max", max(nums))
