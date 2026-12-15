package diff;

import java.util.*;
import static diff.Comparison.Partition;

/** Minimize an existential observation over the finite set of legal input partitions.
 * With at most three arrays there are at most three comparisons and five partitions. */
final class Aliases {
    record Rule(String kind, String condition, boolean complete) {}
    private record Test(int i, int j) {
        boolean holds(int[] shape) { return shape[i] == shape[j]; }
        String text(int[] shape) { return "arg" + i + (holds(shape) ? " == " : " != ") + "arg" + j; }
    }

    static List<Rule> rules(List<Partition> partitions) {
        if (partitions.size() < 2) return List.of();
        var tests = new ArrayList<Test>();
        int[] first = partitions.get(0).owners();
        for (int i = 0; i < first.length; i++) if (first[i] >= 0)
            for (int j = i + 1; j < first.length; j++) if (first[j] >= 0) tests.add(new Test(i, j));

        var result = new ArrayList<Rule>();
        var kinds = new LinkedHashSet<String>();
        partitions.forEach(p -> kinds.addAll(p.evidence().keySet()));
        for (String kind : kinds) {
            var hits = partitions.stream().filter(p -> p.evidence().containsKey(kind)).toList();
            boolean complete = partitions.stream().allMatch(p ->
                    p.evidence().containsKey(kind) || p.warnings().isEmpty());
            if (hits.size() == partitions.size()) {
                result.add(new Rule(kind, "all partitions", true));
                continue;
            }
            // Drop literals only if no excluded or undecided partition would be added.
            var terms = new LinkedHashSet<String>();
            for (var hit : hits) {
                var term = new ArrayList<>(tests);
                for (Test test : tests) {
                    term.remove(test);
                    boolean unsafe = partitions.stream().anyMatch(p -> !p.evidence().containsKey(kind)
                            && term.stream().allMatch(t -> t.holds(hit.owners()) == t.holds(p.owners())));
                    if (unsafe) term.add(test);
                }
                String text = String.join(" && ", term.stream().map(t -> t.text(hit.owners())).toList());
                terms.add(term.size() > 1 ? "(" + text + ")" : text);
            }
            result.add(new Rule(kind, String.join(" || ", terms), complete));
        }
        return result;
    }

    static String describe(int[] shape) {
        var groups = new LinkedHashMap<Integer, List<String>>();
        for (int i = 0; i < shape.length; i++) if (shape[i] >= 0)
            groups.computeIfAbsent(shape[i], key -> new ArrayList<>()).add("arg" + i);
        return String.join(" | ", groups.values().stream().map(g -> String.join(" = ", g)).toList());
    }
}
