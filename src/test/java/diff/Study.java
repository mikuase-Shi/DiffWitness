package diff;

import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Rebuild the evidence without consulting stored answers or benchmark timings. */
public final class Study {
    private static final Path OUT = Path.of("build/study");
    private final List<String> exhaustive = new ArrayList<>(List.of("case,inputs,partitions,observations,cells,l1"));
    private final List<String> hits = new ArrayList<>(List.of(
            "case,seed,uniform_l1,edge_l1,uniform_zeroed_l1,edge_zeroed_l1,uniform_trials,edge_trials"));
    private final List<String> modes = new ArrayList<>(List.of("case,full,distinct,ignore_writes,both_disabled"));

    public static void main(String[] args) throws Exception {
        Files.createDirectories(OUT);
        new Study().run();
    }

    private void run() throws Exception {
        Path root = Files.createTempDirectory("dw-study-");
        try {
            List<Path> dirs = new ArrayList<>();
            for (String line : Files.readAllLines(Path.of("benchmarks/cases.tsv")))
                if (!line.isBlank() && !line.startsWith("#")) dirs.add(Path.of("benchmarks", line.split("\t")[0]+".java"));
            int baselineCount = dirs.size();
            dirs.add(Path.of("examples/trio/Trio.java"));
            var a = dirs.stream().map(p -> p.getParent().resolve("before").resolve(p.getFileName())).toList();
            var b = dirs.stream().map(p -> p.getParent().resolve("after").resolve(p.getFileName())).toList();
            var old = Program.load(a, "run", root.resolve("a"));
            var next = Program.load(b, "run", root.resolve("b"));
            for (int i = 0; i < dirs.size(); i++) {
                Program x = old.get(a.get(i)), y = next.get(b.get(i));
                verify(x, y);
                if (i < baselineCount) {
                    ablate(x, y);
                    sample(x, y);
                }
            }
            Files.write(OUT.resolve("seeds.csv"), hits);
            Files.write(OUT.resolve("exhaustive.csv"), exhaustive);
            Files.write(OUT.resolve("ablation.csv"), modes);
        } finally {
            Program.clean(root);
        }
    }

    private void verify(Program x, Program y) throws Exception {
        var limits = new Limits(2, 2, 8, 4, 128, 5000, true, true);
        var oracle = new Exhaustive(x.method(), y.method(), limits.bound(), limits.length());
        var truth = oracle.enumerate();
        var analysis = Comparison.compare(x, y, limits);
        assertTrue(analysis.warnings().isEmpty(), x.name() + analysis.warnings());
        var found = new TreeMap<String, Map<String, Exhaustive.Cost>>();
        for (var partition : analysis.partitions()) {
            var costs = new TreeMap<String, Exhaustive.Cost>();
            partition.evidence().forEach((key,w) -> costs.put(key, new Exhaustive.Cost(w.cells(), w.magnitude())));
            assertNull(found.put(Arrays.toString(partition.owners()), costs));
        }
        assertEquals(truth, found, x.name());
        var best = truth.values().stream().flatMap(m -> m.values().stream()).min(Comparator.naturalOrder());
        var w = analysis.witness();
        assertEquals(best.orElse(null), w == null ? null : new Exhaustive.Cost(w.cells(), w.magnitude()), x.name());
        int observations = truth.values().stream().mapToInt(Map::size).sum();
        exhaustive.add(String.join(",", x.name(), ""+oracle.inputs(), ""+truth.size(), ""+observations,
                ""+(w == null ? -1 : w.cells()), ""+(w == null ? -1 : w.magnitude())));
    }

    private void ablate(Program x, Program y) {
        var row = new StringJoiner(",").add(x.name());
        for (int mask = 0; mask < 4; mask++) {
            var limits = new Limits(10000, 4, 8, 4, 128, 5000, (mask & 1) == 0, (mask & 2) == 0);
            var analysis = Comparison.compare(x, y, limits);
            assertTrue(analysis.warnings().isEmpty(), x.name() + analysis.warnings());
            row.add(analysis.witness() == null ? "0" : "1");
        }
        modes.add(row.toString());
    }

    // Decimal literals in this fixture family only. No Java lexer or evaluation of expressions.
    private static List<Integer> edges(Program a, Program b, int bound) {
        var values = new TreeSet<>(List.of(-1, 0, 1, -bound, bound));
        var matcher = java.util.regex.Pattern.compile("(?<![\\w])-?\\d+").matcher(a.source() + "\n" + b.source());
        while (matcher.find()) {
            long n = Long.parseLong(matcher.group());
            for (long k = n - 1; k <= n + 1; k++) if (Math.abs(k) <= bound) values.add((int) k);
        }
        return List.copyOf(values);
    }

    private void sample(Program x, Program y) {
        var limits = Limits.defaults();
        var edges = edges(x, y, limits.bound());
        for (int i = 0; i <= 20; i++) {
            int base = i == 20 ? 42 : i;
            long seed = (long) base ^ x.name().hashCode();
            var uniform = Benchmark.random(x, y, limits, 1000, seed, List.of());
            var edge = Benchmark.random(x, y, limits, 1000, seed, edges);
            hits.add(String.join(",", x.name(), ""+base, ""+uniform.magnitude(), ""+edge.magnitude(),
                    ""+zeroed(x, y, uniform.input()), ""+zeroed(x, y, edge.input()),
                    ""+uniform.trials(), ""+edge.trials()));
        }
    }

    // Greedy postprocessing keeps the alias shape and lengths fixed. Discard a
    // proposed zero if it would erase all observable differences.
    private static int zeroed(Program x, Program y, Object[] args) {
        if (args == null) return -1;
        var seen = new HashSet<int[]>();
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof Integer n) {
                args[i] = 0;
                if (!different(x, y, args)) args[i] = n;
            } else if (args[i] instanceof int[] a && seen.add(a)) {
                for (int j = 0; j < a.length; j++) {
                    int old = a[j];
                    a[j] = 0;
                    if (!different(x, y, args)) a[j] = old;
                }
            }
        }
        return Replay.magnitude(args);
    }

    private static boolean different(Program x, Program y, Object[] args) {
        return Replay.run(x.method(), args).difference(Replay.run(y.method(), args), true) != null;
    }
}
