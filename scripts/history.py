"""Analyze three local reductions and optionally replay witnesses on pinned upstream blobs."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
HISTORY = ROOT / "benchmarks/history"
URL = "https://raw.githubusercontent.com/TheAlgorithms/Java/"
# Access an instance helper and a private recurrence without modifying either source.
PROBE = """import java.util.Arrays;
public class OriginalProbe {
    public static void main(String[] args) throws Exception {
        int[] values = Arrays.stream(args).skip(1).mapToInt(Integer::parseInt).toArray();
        switch (args[0]) {
            case "AbsTie" -> {
                var method = Class.forName("com.thealgorithms.maths.AbsoluteMax")
                        .getMethod("getMaxValue", int[].class);
                System.out.println(method.invoke(null, (Object) values));
            }
            case "SortSlice" -> {
                var cls = Class.forName("com.thealgorithms.sorts.TimSort");
                var ctor = cls.getDeclaredConstructor(int[].class);
                ctor.setAccessible(true);
                var method = cls.getDeclaredMethod("insertion_sort", int[].class, int.class, int.class);
                method.setAccessible(true);
                method.invoke(ctor.newInstance((Object) values), values, 1, values.length - 1);
                System.out.println(Arrays.toString(values));
            }
            case "FibZero" -> {
                var method = Class.forName("Fibonacci").getDeclaredMethod("fibMemo", int.class);
                method.setAccessible(true);
                System.out.println(method.invoke(null, values[0]));
            }
            default -> throw new IllegalArgumentException(args[0]);
        }
    }
}
"""


def replay(folder, cache, name, meta, side, values):
    record = meta[side]
    blob = cache / (record["sha256"] + ".java")
    if not blob.exists():
        url = URL + record["commit"] + "/" + meta["path"]
        data = subprocess.check_output(["curl", "--fail", "--location", "--silent", "--show-error",
                                        "--retry", "2", "--max-time", "45", url], timeout=150)
    else:
        data = blob.read_bytes()
    if hashlib.sha256(data).hexdigest() != record["sha256"]:
        raise ValueError(f"Source digest mismatch for {name} {side}")
    if not blob.exists():
        blob.write_bytes(data)
    dest = folder / name / side
    dest.mkdir(parents=True)
    source = dest / (meta["class"] + ".java")
    source.write_bytes(data)
    probe = dest / "OriginalProbe.java"
    probe.write_text(PROBE, encoding="utf-8")
    subprocess.run(["javac", "-proc:none", "--release", "17", "-encoding", "UTF-8", "-classpath",
                    str(dest), "-d", str(dest), str(source), str(probe)], check=True, timeout=30)
    return json.loads(subprocess.check_output(["java", "-cp", str(dest), "OriginalProbe",
                                              name, *map(str, values)], timeout=10, text=True))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--upstream", action="store_true",
                        help="download, verify, compile and execute the six original Java files")
    args = parser.parse_args()
    cache = ROOT / "build/history-sources"
    if args.upstream:
        cache.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        base = Path(tmp)
        for name, meta in json.loads((HISTORY / "sources.json").read_text()).items():
            files = [HISTORY / side / (name + ".java") for side in ("before", "after")]
            report = base / name / "report.html"
            subprocess.run([ROOT / "diffwitness", "compare", *files, "--method", "run", "--report", report],
                           check=True, timeout=60, stdout=subprocess.DEVNULL)
            analysis = json.loads(report.with_name("result.json").read_text())["analysis"]
            if analysis["status"] != "DIFFERENT" or analysis["warnings"]:
                raise RuntimeError(f"Incomplete result for {name}")
            w = analysis["witness"]
            array = name == "SortSlice"
            values = w["arguments"][0] if array else w["arguments"]
            outcomes = []
            for side in ("before", "after"):
                output = w[side]["output"]
                expected = output["arrays"]["0"] if array else output["returned"]
                if args.upstream:
                    actual = replay(base, cache, name, meta, side, values)
                    if actual != expected:
                        raise RuntimeError(f"{name} {side} expected {expected}, observed {actual}")
                outcomes.append(expected)
            if outcomes[0] == outcomes[1]:
                raise RuntimeError(f"Expected different outcomes for {name}")
            print(name, values, *outcomes, "upstream verified" if args.upstream else "local reductions")


if __name__ == "__main__":
    main()
