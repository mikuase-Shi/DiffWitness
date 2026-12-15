package diff;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;

/** Fixed-seed uniform sampling on precisely the symbolic input domain. */
final class Benchmark {
    private record Case(String id, String category, String expected, Path left, Path right) {}
    record Sample(boolean hit, int trials, long nanos, int cells, int magnitude, Object[] input) {}

    static void run(Path manifest, Path output, int samples, long seed, boolean force) throws Exception {
        if (samples < 1) throw new IllegalArgumentException("Positive sample count required");
        var rows = new ArrayList<Case>();
        Path dir = manifest.toAbsolutePath().getParent();
        for (String line : Files.readAllLines(manifest)) {
            if (line.startsWith("#") || line.isBlank()) continue;
            String[] fields = line.split("\\t");
            rows.add(new Case(fields[0], fields[1], fields[2], dir.resolve("before/"+fields[0]+".java"),
                    dir.resolve("after/"+fields[0]+".java")));
        }
        if (rows.isEmpty() || rows.stream().map(Case::id).distinct().count() != rows.size())
            throw new IllegalArgumentException("Expected unique case names");
        var inputs = new ArrayList<>(List.of(manifest));
        rows.forEach(row -> { inputs.add(row.left()); inputs.add(row.right()); });
        Outputs.check(inputs, List.of(output), force);
        Path root = Files.createTempDirectory("diff-bench-");
        try {
            var left = Program.load(rows.stream().map(Case::left).toList(), "run", root.resolve("left"));
            var right = Program.load(rows.stream().map(Case::right).toList(), "run", root.resolve("right"));
            var text = new java.io.StringWriter();
            try (var out = new PrintWriter(text)) {
                out.println("case,group,expected,observed,queries,solver_ms,cells,l1,random_hit,trials,random_ns,random_cells,random_l1,seed,budget,warnings,replay_pairs,first_verified_ns");
                for (var c : rows) {
                    Program a = left.get(c.left()), b = right.get(c.right());
                    Limits limits = Limits.defaults();
                    var r = Comparison.compare(a, b, limits);
                    var w = r.witness();
                    String label = w == null ? r.status() : w.kind();
                    Sample sample = random(a, b, limits, samples, seed ^ c.id().hashCode(), List.of());
                    System.out.println(c.id() + " " + label + " " + r.warnings());
                    out.printf("%s,%s,%s,%s,%d,%d,%d,%d,%b,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",
                            c.id(), c.category(), c.expected(), label, r.checks(), r.millis(),
                            w == null ? -1 : w.cells(), w == null ? -1 : w.magnitude(),
                            sample.hit, sample.trials, sample.nanos, sample.cells, sample.magnitude,
                            seed, samples, r.warnings().size(), r.replayPairs(), r.firstVerifiedNanos());
                }
            }
            Outputs.save(output, text.toString(), force);
        } finally {
            Program.clean(root);
        }
    }

    static Sample random(Program a, Program b, Limits limits, int samples, long seed, List<Integer> edges) {
        Random rnd = new Random(seed);
        var shapes = Inputs.shapes(a.method().getParameterTypes(), limits.aliases());
        long t = System.nanoTime();
        for (int trial = 1; trial <= samples; trial++) {
            int[] ids = shapes.get(rnd.nextInt(shapes.size()));
            Object[] args = new Object[ids.length];
            for (int i = 0; i < ids.length; i++) {
                if (ids[i] < 0) args[i] = scalar(rnd, limits, edges);
                else if (ids[i] < i) args[i] = args[ids[i]];
                else {
                    int[] array = new int[rnd.nextInt(limits.length()+1)];
                    for (int j = 0; j < array.length; j++) array[j] = scalar(rnd, limits, edges);
                    args[i] = array;
                }
            }
            var old = Replay.run(a.method(), args);
            var next = Replay.run(b.method(), args);
            if (old.difference(next, limits.mutations()) != null)
                return new Sample(true, trial, System.nanoTime()-t, Replay.cells(args), Replay.magnitude(args), args);
        }
        return new Sample(false, samples, System.nanoTime()-t, -1, -1, null);
    }

    private static int scalar(Random rnd, Limits limits, List<Integer> edges) {
        if (!edges.isEmpty() && rnd.nextBoolean()) return edges.get(rnd.nextInt(edges.size()));
        return rnd.nextInt(limits.bound()*2 + 1)-limits.bound();
    }
}
