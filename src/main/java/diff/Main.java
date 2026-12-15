package diff;

import java.nio.file.*;
import java.util.*;

public final class Main {
    private static final String HELP = """
            DiffWitness | bounded Java regression analysis
            ./diffwitness compare OLD.java NEW.java --method NAME [options]
              --report PATH      Offline HTML report (default out/report.html)
              --json PATH        Machine-readable result (default next to HTML)
              --junit PATH       JUnit 5 source for a witness (default beside HTML)
              --bound N          Scalar and initial element magnitude (10000, max 1000000)
              --length N         Array length limit (4, max 20)
              --loops N          Back-edge budget per call and edge (8, max 256)
              --calls N          Nested call depth (4, max 32)
              --paths N          Terminal path budget per shape and side (128, max 512)
              --timeout N        Milliseconds per solver query (5000, max 60000)
              --distinct         Exclude shared array arguments
              --ignore-writes    Compare only return values and exception types
              --force            Replace existing output files, never inputs
              --fail-on-diff     Exit 1 on a validated change (unknown 2, input/error 3)
            ./diffwitness bench CASES.tsv OUTPUT.csv [samples] [seed] [--force]
            Use trusted, self-contained Java sources only. Witnesses run on the local JVM.
            """;

    public static void main(String[] args) {
        try {
            int status = run(args);
            if (status != 0) System.exit(status);
        } catch (Exception e) {
            System.err.println("DiffWitness: " + e.getMessage());
            if (Boolean.getBoolean("diff.debug")) e.printStackTrace();
            System.exit(3);
        }
    }

    static int run(String[] args) throws Exception {
        if (args.length == 0 || args[0].equals("--help")) {
            System.out.print(HELP);
            return 0;
        }
        if (args[0].equals("bench")) {
            boolean force = args[args.length - 1].equals("--force");
            if (force) args = Arrays.copyOf(args, args.length - 1);
            if (args.length < 3 || args.length > 5) throw new IllegalArgumentException(HELP);
            Benchmark.run(Path.of(args[1]), Path.of(args[2]), args.length >= 4 ? Integer.parseInt(args[3]) : 1000,
                    args.length >= 5 ? Long.parseLong(args[4]) : 42, force);
            return 0;
        }
        if (!args[0].equals("compare") || args.length < 5) throw new IllegalArgumentException(HELP);
        Map<String, String> opts = new HashMap<>();
        for (int i = 3; i < args.length; i++) {
            String key = args[i];
            if (Set.of("--force","--distinct","--ignore-writes","--fail-on-diff").contains(key)) opts.put(key, "true");
            else if (Set.of("--method","--report","--json","--junit","--bound","--length","--loops",
                    "--calls","--paths","--timeout").contains(key) && i+1 < args.length) opts.put(key, args[++i]);
            else throw new IllegalArgumentException("Unknown option or missing value: " + key);
        }
        String method = Objects.requireNonNull(opts.get("--method"), "--method is required");
        var d = Limits.defaults();
        Limits limits = new Limits(num(opts,"bound",d.bound()), num(opts,"length",d.length()),
                num(opts,"loops",d.loops()), num(opts,"calls",d.calls()), num(opts,"paths",d.paths()),
                num(opts,"timeout",d.timeout()), !opts.containsKey("--distinct"), !opts.containsKey("--ignore-writes"));
        Path left = Path.of(args[1]), right = Path.of(args[2]);
        Path html = Path.of(opts.getOrDefault("--report","out/report.html"));
        Path json = Path.of(opts.getOrDefault("--json",html.resolveSibling("result.json").toString()));
        Path tmp = Files.createTempDirectory("diffwitness-");
        try {
            var old = Program.load(List.of(left), method, tmp.resolve("before")).get(left);
            var next = Program.load(List.of(right), method, tmp.resolve("after")).get(right);
            String testName = Regression.className(next) + ".java";
            Path junit = Path.of(opts.getOrDefault("--junit", html.resolveSibling(testName).toString()));
            if (!junit.getFileName().toString().equals(testName))
                throw new IllegalArgumentException("JUnit file must be named " + testName);
            boolean force = opts.containsKey("--force");
            var result = Comparison.compare(old, next, limits);
            Outputs.check(List.of(left, right), result.witness() == null
                    ? List.of(html, json) : List.of(html, json, junit), force);
            Report.write(old, next, result, html, json, junit, force);
            System.out.println(result.status() + "  " + method + "  " + result.checks() + " queries  " + result.millis() + " ms");
            var w = result.witness();
            if (w != null) {
                System.out.println("JVM verified · " + w.kind() + " · " + Report.arguments(w));
                System.out.println("Before: " + Report.describe(w.before().output()));
                System.out.println("After:  " + Report.describe(w.after().output()));
                if (result.sharingRequired()) System.out.println("Requires shared arguments within these bounds.");
                for (var rule : result.aliasRules())
                    System.out.println(rule.kind() + " possible in " + rule.condition()
                            + (rule.complete() ? "" : " (partial coverage)"));
                for (var partition : result.partitions())
                    partition.triggers().forEach((kind, trigger) -> System.out.println(
                            kind + " · " + trigger.coverage() + " · " + trigger.condition()));
                System.out.println("Minimality: " + result.minimality());
                System.out.println("JUnit:  " + junit);
            } else if (Files.exists(junit)) {
                System.err.println("No new JUnit generated. Existing file unchanged: " + junit);
            }
            result.warnings().forEach(warning -> System.err.println("Incomplete: " + warning));
            System.out.println("Report: " + html + " · " + json);
            if (result.status().equals("UNKNOWN")) return 2;
            return w != null && opts.containsKey("--fail-on-diff") ? 1 : 0;
        } finally {
            Program.clean(tmp);
        }
    }

    private static int num(Map<String, String> values, String key, int fallback) {
        return Integer.parseInt(values.getOrDefault("--" + key, String.valueOf(fallback)));
    }
}
