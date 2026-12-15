"""Black-box checks for the built CLI. Run after ./gradlew prepare."""
import csv
import json
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def check(folder, name, files, method, flags, status, code=0):
    report = folder / name / "index.html"
    args = ["./diffwitness", "compare", *files, "--method", method,
            "--report", str(report), *flags]
    run = subprocess.run(args, cwd=ROOT, text=True, capture_output=True, timeout=60)
    assert run.returncode == code, (args, run.stdout, run.stderr)
    data = json.loads(report.with_name("result.json").read_text())["analysis"]
    assert data["status"] == status, data
    assert "@@" not in report.read_text()
    assert report.with_name("RegressionTest.java").exists() == (status == "DIFFERENT")
    print(name, status)
    return data["witness"]


def main():
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp)
        shared = [f"examples/shared-buffer/{side}/Buffer.java" for side in ("before", "after")]
        match = check(folder, "shared", shared, "adjust", ["--fail-on-diff"], "DIFFERENT", 1)
        assert match["owners"] == [0, 0] and match["kind"] == "MUTATION"
        for flag in ("--distinct", "--ignore-writes"):
            check(folder, flag[2:], shared, "adjust", [flag], "NO_DIFF_WITHIN_BOUNDS")
        discount = ["examples/discount/before/Original.java", "examples/discount/after/Modified.java"]
        assert check(folder, "price", discount, "discount", [], "DIFFERENT")["arguments"] == [100]
        guard = [f"examples/guard/{side}/Lookup.java" for side in ("before", "after")]
        assert check(folder, "guard", guard, "read", [], "DIFFERENT")["kind"] == "EXCEPTION"
        total = [f"examples/refactor/{side}/Total.java" for side in ("before", "after")]
        check(folder, "refactor", total, "sum", [], "NO_DIFF_WITHIN_BOUNDS")
        check(folder, "bounded", total, "sum", ["--loops", "0"], "UNKNOWN", 2)
        csv_path = folder / "repeat.csv"
        subprocess.run(["./diffwitness", "bench", "benchmarks/cases.tsv", str(csv_path), "1000", "42"],
                       cwd=ROOT, check=True, timeout=180, stdout=subprocess.DEVNULL)
        with csv_path.open() as f:
            rows = list(csv.DictReader(f))
        assert len(rows) == 40
        assert all(r["observed"] == r["expected"] and r["warnings"] == "0" for r in rows)
        assert sum(r["random_hit"] == "true" for r in rows) == 23
        print("40 labels matched, 23 random hits")


if __name__ == "__main__":
    main()
