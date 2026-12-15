package diff;

import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Rebuild the evidence without consulting stored answers or benchmark timings. */
public final class Study {
    private static final Path OUT = Path.of("build/study");
    private final List<String> exhaustive = new ArrayList<>(List.of("case,inputs,partitions,observations,cells,l1"));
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
                if (i < baselineCount) ablate(x, y);
            }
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
}
