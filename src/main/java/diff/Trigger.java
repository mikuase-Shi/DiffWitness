package diff;

import com.microsoft.z3.*;
import java.util.*;

/** A rectangular trigger grown around a replayed scalar witness, with two proof obligations. */
record Trigger(String condition, String coverage, String reason) {
    static Trigger infer(Inputs in, Query q, BoolExpr delta, Object[] point, int bound) {
        int[] lo = Arrays.stream(point).mapToInt(x -> (Integer) x).toArray();
        int[] hi = lo.clone();
        // The initial singleton was already replayed. Expand only after proving box => delta.
        for (int i = 0; i < lo.length; i++) {
            for (int step : new int[]{-1, 1}) {
                int[] side = step < 0 ? lo : hi;
                int room = bound - step * side[i];
                while (room > 0) {
                    int size = (room + 1) / 2;
                    side[i] += step * size;
                    var outside = in.z.mkAnd(box(in, lo, hi), in.z.mkNot(delta));
                    var status = q.probe(outside);
                    if (status == Status.UNSATISFIABLE) {
                        room -= size;
                    } else {
                        side[i] -= step * size;
                        if (status == Status.UNKNOWN)
                            return new Trigger(render(lo, hi, bound), "SUFFICIENT", "Interval query undecided");
                        room = size - 1;
                    }
                }
            }
        }
        String condition = render(lo, hi, bound);
        if (!q.warnings.isEmpty()) return new Trigger(condition, "SUFFICIENT", "Incomplete exploration");
        // Prove the converse independently. A non-rectangular set may have other witnesses.
        var remainder = q.probe(in.z.mkAnd(delta, in.z.mkNot(box(in, lo, hi))));
        return switch (remainder) {
            case UNSATISFIABLE -> new Trigger(condition, "EXACT_WITHIN_BOUNDS", "");
            case SATISFIABLE -> new Trigger(condition, "SUFFICIENT", "Other triggering inputs exist");
            case UNKNOWN -> new Trigger(condition, "SUFFICIENT", "Coverage query undecided");
        };
    }

    private static BoolExpr box(Inputs in, int[] lo, int[] hi) {
        List<BoolExpr> clauses = new ArrayList<>();
        for (int i = 0; i < lo.length; i++) {
            var x = ((Inputs.Num) in.args[i]).bits();
            clauses.add(in.z.mkBVSGE(x, in.bv(lo[i])));
            clauses.add(in.z.mkBVSLE(x, in.bv(hi[i])));
        }
        return in.z.mkAnd(clauses.toArray(BoolExpr[]::new));
    }

    private static String render(int[] lo, int[] hi, int bound) {
        var clauses = new ArrayList<String>();
        for (int i = 0; i < lo.length; i++) {
            if (lo[i] == hi[i]) clauses.add("arg" + i + " == " + lo[i]);
            else {
                if (lo[i] > -bound) clauses.add("arg" + i + " >= " + lo[i]);
                if (hi[i] < bound) clauses.add("arg" + i + " <= " + hi[i]);
            }
        }
        return clauses.isEmpty() ? "true" : String.join(" && ", clauses);
    }
}
