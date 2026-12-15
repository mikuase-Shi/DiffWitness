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

    static void write(Program a, Program b, Result r, Path html, Path json, Path junit, boolean force) throws IOException {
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
        fields.put("cost", w == null ? "" : w.cells() + (w.cells() == 1 ? " cell" : " cells") + " &nbsp; · &nbsp; L1 = " + w.magnitude()
                + " &nbsp; · &nbsp; " + (r.minimality().equals("PROVEN_WITHIN_BOUNDS")
                        ? "Minimum within bounds" : "Minimum unconfirmed"));
        fields.put("old", side(a, w == null ? null : w.before(), "Before"));
        fields.put("new", side(b, w == null ? null : w.after(), "After"));
        fields.put("change", change(w) + (r.sharingRequired()
                ? "<small>Requires shared arguments within these bounds.</small>" : ""));
        fields.put("partitions", partitions(r));
        fields.put("diagnosis", diagnosis(r));
        fields.put("stats", r.partitions().size() + " alias partitions · " + r.beforePaths() + " + " + r.afterPaths()
                + " paths · " + r.pairs() + " pairs · " + r.checks() + " solver queries · " + r.millis() + " ms");
        Limits l = r.limits();
        fields.put("limits", "±" + l.bound() + " integers · length ≤ " + l.length() + " · " + l.loops()
                + " back edges · depth " + l.calls() + " · path cap " + l.paths() + " · " + l.timeout()
                + " ms/query · " + (l.aliases() ? "all aliases" : "distinct arrays")
                + (l.mutations() ? " · writes included" : " · writes ignored"));
        String test = w == null ? "" : Regression.junit(b, r);
        fields.put("test", w == null ? "" : "<details open><summary>" + Regression.className(b) + ".java</summary><pre>"
                + esc(test) + "</pre></details>");
        String page;
        try (var stream = Report.class.getResourceAsStream("/report.html")) {
            page = new String(Objects.requireNonNull(stream).readAllBytes(), StandardCharsets.UTF_8);
        }
        page = Pattern.compile("@@([a-z]+)@@").matcher(page)
                .replaceAll(m -> Matcher.quoteReplacement(fields.get(m.group(1))));
        String data = new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(
                Map.of("method", a.method().getName(), "before", a.name(), "after", b.name(), "analysis", r));
        Outputs.save(html, page, force);
        Outputs.save(json, data + "\n", force);
        if (w != null) Outputs.save(junit, test, force);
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

    private static String diagnosis(Result r) {
        var out = new StringBuilder();
        for (var rule : r.aliasRules()) {
            out.append("<div class='rule'><label>").append(rule.kind()).append("</label><code>")
                    .append(esc(rule.condition())).append("</code><small>")
                    .append(rule.complete() ? "Verified partitions" : "Partial coverage").append("</small></div>");
        }
        for (var p : r.partitions()) p.triggers().forEach((kind, t) -> {
            out.append("<div class='rule'><label>").append(kind).append("</label><code>")
                    .append(esc(t.condition())).append("</code><small>")
                    .append(t.coverage().equals("EXACT_WITHIN_BOUNDS") ? "Exact within bounds"
                            : "Sufficient · " + esc(t.reason())).append("</small></div>");
        });
        if (out.isEmpty()) return "";
        String heading = r.partitions().size() > 1
                ? "Which alias relationships admit a difference?" : "Which inputs trigger a difference?";
        return "<section class='diagnosis'><h2>" + heading + "</h2>" + out + "</section>";
    }

    private static String partitions(Result r) {
        if (r.partitions().size() < 2) return "";
        var out = new StringBuilder("<details open><summary>Evidence by alias partition</summary>"
                + "<p class='key'>An equals sign joins references to one object. A vertical bar separates distinct objects."
                + " Expand a row for its JVM replay.</p>");
        for (Partition p : r.partitions()) {
            String name = esc(Aliases.describe(p.owners()));
            var keys = p.evidence().keySet();
            String labels = keys.isEmpty() ? p.status() : String.join(" + ", keys);
            out.append("<details class='partition'><summary><code>").append(name)
                    .append("</code><span>").append(labels).append("</span><small>")
                    .append(p.queries()).append(" queries</small></summary>");
            if (keys.isEmpty()) out.append("<p class='key'>No witness in the explored paths.</p>");
            p.evidence().forEach((key, w) -> out.append("<pre>").append(key).append(" · ")
                    .append(esc(arguments(w))).append("\nBefore    ").append(esc(describe(w.before().output())))
                    .append("\nAfter     ").append(esc(describe(w.after().output()))).append("</pre>"));
            if (!p.warnings().isEmpty()) out.append("<p class='warn'>")
                    .append(esc(String.join(" · ", p.warnings()))).append("</p>");
            out.append("</details>");
        }
        return out.append("</details>").toString();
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
