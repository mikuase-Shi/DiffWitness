package diff;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import static diff.Comparison.*;

/** Offline report. User source and solver output are always emitted as escaped text. */
final class Report {
    static String arguments(Witness w) {
        StringJoiner out = new StringJoiner(", ");
        for (int i = 0; i < w.arguments().length; i++) {
            Object x = w.arguments()[i];
            String value = x instanceof int[] a ? (w.owners()[i] == i ? Arrays.toString(a) : "arg" + w.owners()[i])
                    : String.valueOf(x);
            out.add("arg" + i + " = " + value);
        }
        return out.length() == 0 ? "()" : out.toString();
    }

    static String describe(Replay.Output value) {
        StringBuilder s = new StringBuilder(value.summary());
        value.arrays().forEach((i, a) -> s.append("  arg").append(i).append(" = ").append(Arrays.toString(a)));
        return s.toString();
    }

    static void write(Program a, Program b, Result r, Path html, Path json, Path junit) throws IOException {
        Witness w = r.witness();
        var fields = new HashMap<String, String>();
        fields.put("method", esc(a.method().getName()) + "()");
        fields.put("kind", w == null ? r.status() : w.kind());
        fields.put("title", title(r));
        fields.put("state", w == null ? "none" : "verified");
        fields.put("badge", w == null ? "Bounded analysis" : "JVM replay verified");
        fields.put("warnings", r.warnings().isEmpty() ? "" :
                "<p class='warn'>Incomplete search · " + esc(String.join(" · ", r.warnings())) + "</p>");
        fields.put("input", w == null ? "No verified witness" : esc(arguments(w)));
        fields.put("cost", w == null ? "" : w.cells() + (w.cells() == 1 ? " cell" : " cells") + " &nbsp; · &nbsp; L1 = " + w.magnitude());
        fields.put("old", side(a, w == null ? null : w.before(), "Before"));
        fields.put("new", side(b, w == null ? null : w.after(), "After"));
        fields.put("change", change(w) + (r.sharingRequired()
                ? "<small>Requires shared arguments within these bounds.</small>" : ""));
        fields.put("partitions", partitions(r));
        fields.put("stats", r.partitions().size() + " alias partitions · " + r.beforePaths() + " + " + r.afterPaths()
                + " paths · " + r.pairs() + " pairs · " + r.checks() + " solver queries · " + r.millis() + " ms");
        Limits l = r.limits();
        fields.put("limits", "±" + l.bound() + " integers · length ≤ " + l.length() + " · " + l.loops()
                + " back edges · depth " + l.calls() + " · path cap " + l.paths() + " · " + l.timeout()
                + " ms/query · " + (l.aliases() ? "all aliases" : "distinct arrays")
                + (l.mutations() ? " · writes included" : " · writes ignored"));
        String test = w == null ? "" : Regression.junit(b, r);
        fields.put("test", w == null ? "" : "<details open><summary>RegressionTest.java</summary><pre>"
                + esc(test) + "</pre></details>");
        String page;
        try (var stream = Report.class.getResourceAsStream("/report.html")) {
            page = new String(Objects.requireNonNull(stream).readAllBytes(), StandardCharsets.UTF_8);
        }
        page = Pattern.compile("@@([a-z]+)@@").matcher(page)
                .replaceAll(m -> Matcher.quoteReplacement(fields.get(m.group(1))));
        save(html, page);
        save(json, new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(
                Map.of("method", a.method().getName(), "before", a.name(), "after", b.name(), "analysis", r)) + "\n");
        if (w != null) save(junit, test);
    }

    private static void save(Path path, String content) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        Files.writeString(path, content);
    }

    private static String title(Result r) {
        if (r.witness() == null) return r.warnings().isEmpty() ?
                "No difference within bounds" : "Inconclusive search";
        return switch (r.witness().kind()) {
            case "MUTATION" -> "Array contents changed";
            case "EXCEPTION" -> "Exception behavior changed";
            default -> "Return value changed";
        };
    }

    private static String partitions(Result r) {
        if (r.partitions().size() < 2) return "";
        StringBuilder out = new StringBuilder("<details><summary>Does sharing matter?</summary><pre>");
        for (Partition p : r.partitions()) {
            StringJoiner bindings = new StringJoiner(", ");
            for (int i = 0; i < p.owners().length; i++)
                if (p.owners()[i] >= 0 && p.owners()[i] != i)
                    bindings.add("arg" + i + " = arg" + p.owners()[i]);
            String name = p.shared() ? bindings.toString() : "Distinct arrays";
            out.append(String.format("%-32s %-24s %d queries%n", name, p.status(), p.queries()));
        }
        return out.append("</pre></details>").toString();
    }

    private static String change(Witness w) {
        if (w == null) return "<p>Check the bounds and warnings before drawing conclusions.</p>";
        var old = w.before().output();
        var next = w.after().output();
        StringBuilder changes = new StringBuilder();
        if (!old.summary().equals(next.summary())) changes.append("<p>").append(esc(old.summary()))
                .append(" → ").append(esc(next.summary())).append("</p>");
        old.arrays().forEach((i, before) -> {
            if (w.owners()[i] != i) return;
            int[] after = next.arrays().get(i);
            for (int k = 0; k < before.length; k++) if (before[k] != after[k])
                changes.append("<p>arg").append(i).append("[").append(k).append("] &nbsp; ")
                        .append(before[k]).append(" → ").append(after[k]).append("</p>");
        });
        return changes.toString();
    }

    private static String side(Program p, Trace t, String label) {
        StringBuilder s = new StringBuilder("<section><h2>").append(label).append("<small>")
                .append(esc(p.name())).append(".java</small></h2>");
        if (t != null) s.append("<div class='result'>").append(esc(describe(t.output()))).append("</div>");
        s.append("<div class='code'>");
        int n = 0;
        for (String line : p.source().lines().toList()) {
            n++;
            boolean hit = t != null && t.lines().contains(n);
            s.append(hit ? "<div class='hit'>" : "<div>").append("<i>").append(n).append("</i>")
                    .append(esc(line)).append("</div>");
        }
        s.append("</div>");
        if (t != null) s.append("<details><summary>Path &amp; constraints</summary><pre>")
                .append(esc(t.lines().toString())).append("\n\n").append(esc(t.condition())).append("</pre></details>");
        return s.append("</section>").toString();
    }

    private static String esc(String text) {
        return text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");
    }
}
