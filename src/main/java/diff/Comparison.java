package diff;

import com.microsoft.z3.*;
import diff.Explorer.Exit;
import diff.Inputs.Ref;

import java.util.*;

/** Relational queries and concrete validation. No Z3 object escapes its Context. */
final class Comparison {
    static { System.loadLibrary("z3"); }

    record Trace(List<Integer> lines, String condition, Replay.Output output) {}
    record Witness(String kind, Object[] arguments, int[] owners, Trace before, Trace after,
                   int cells, int magnitude) {}
    record Partition(int[] owners, String status, int pairs, int queries) {
        boolean shared() {
            for (int i = 0; i < owners.length; i++)
                if (owners[i] >= 0 && owners[i] != i) return true;
            return false;
        }
    }
    record Result(String status, Limits limits, Witness witness, Set<String> warnings,
                  List<Partition> partitions, int beforePaths, int afterPaths, int pairs, int checks,
                  int replayPairs, long firstVerifiedNanos, long millis) {
        @com.fasterxml.jackson.annotation.JsonProperty
        public String minimality() {
            if (witness == null) return "NOT_APPLICABLE";
            return warnings.isEmpty() ? "PROVEN_WITHIN_BOUNDS" : "UNCONFIRMED";
        }

        @com.fasterxml.jackson.annotation.JsonProperty
        public boolean sharingRequired() {
            return witness != null && partitions.stream().anyMatch(p ->
                    !p.shared() && p.status().equals("NO_DIFF_WITHIN_BOUNDS"));
        }
    }
    private record Pair(Exit left, Exit right, BoolExpr delta) {}

    static Result compare(Program before, Program after, Limits limits) {
        long start = System.nanoTime();
        Class<?>[] types = before.method().getParameterTypes();
        if (!Arrays.equals(types, after.method().getParameterTypes())
                || before.method().getReturnType() != after.method().getReturnType())
            throw new IllegalArgumentException("Method signatures differ");
        List<int[]> shapes = Inputs.shapes(types, limits.aliases());
        Set<String> warnings = new LinkedHashSet<>();
        int oldPaths = 0, newPaths = 0, pairs = 0, checks = 0;
        var partitions = new ArrayList<Partition>();
        int replays = 0;
        long firstVerified = -1;
        Witness best = null;
        try (Context z = new Context()) {
            for (int[] shape : shapes) {
                Inputs in = new Inputs(z, shape, limits);
                var localWarnings = new LinkedHashSet<String>();
                Query q = new Query(in, limits, localWarnings);
                boolean found = false;
                var left = new Explorer(in, q, limits, before).explore();
                var right = new Explorer(in, q, limits, after).explore();
                oldPaths += left.size();
                newPaths += right.size();
                pairs += left.size() * right.size();
                var choices = new ArrayList<Pair>();
                for (Exit a : left) for (Exit b : right) {
                    BoolExpr change = delta(in, a, b, limits);
                    if (!change.isFalse()) choices.add(new Pair(a, b, z.mkAnd(a.condition(), b.condition(), change)));
                }
                if (!choices.isEmpty()) {
                    BoolExpr any = z.mkOr(choices.stream().map(Pair::delta).toArray(BoolExpr[]::new));
                    if (q.sat(any)) {
                        Model model = reduce(q, in, any);
                        Pair match = choices.stream().filter(p -> model.eval(p.delta(), true).isTrue())
                                .findFirst().orElseThrow();
                        Object[] args = in.concrete(model);
                        Trace a = validate(before, args, in, model, match.left());
                        Trace b = validate(after, args, in, model, match.right());
                        String kind = a.output().difference(b.output(), limits.mutations());
                        if (kind == null) throw new IllegalStateException("Model divergence");
                        if (replays++ == 0) firstVerified = System.nanoTime() - start;
                        found = true;
                        Witness candidate = new Witness(kind, args, shape, a, b, Replay.cells(args), Replay.magnitude(args));
                        if (best == null || candidate.cells() < best.cells()
                                || candidate.cells() == best.cells() && candidate.magnitude() < best.magnitude())
                            best = candidate;
                    }
                }
                partitions.add(new Partition(shape, verdict(found, localWarnings), left.size() * right.size(), q.checks));
                warnings.addAll(localWarnings);
                checks += q.checks;
            }
        }
        String status = verdict(best != null, warnings);
        return new Result(status, limits, best, warnings, partitions, oldPaths, newPaths, pairs, checks,
                replays, firstVerified, (System.nanoTime() - start) / 1_000_000);
    }

    private static String verdict(boolean found, Set<String> warnings) {
        return found ? "DIFFERENT" : warnings.isEmpty() ? "NO_DIFF_WITHIN_BOUNDS" : "UNKNOWN";
    }

    // Compare only caller-visible cells. Padding and temporary allocations are private.
    private static BoolExpr delta(Inputs in, Exit a, Exit b, Limits limits) {
        Context z = in.z;
        if (!Objects.equals(a.exception(), b.exception())) return z.mkTrue();
        var clauses = new ArrayList<BoolExpr>();
        if (a.result() != null && !a.result().equals(b.result())) {
            // Canonicalize commutative sums before bit-blasting reordered reductions.
            var params = z.mkParams();
            params.add("sort_sums", true);
            BoolExpr eq = (BoolExpr) z.mkEq(a.result(), b.result()).simplify(params);
            if (!eq.isTrue()) clauses.add(z.mkNot(eq));
        }
        if (limits.mutations()) for (Ref ref : in.heap.keySet()) {
            var old = a.heap().get(ref);
            var next = b.heap().get(ref);
            if (old.data().equals(next.data())) continue;
            for (int j = 0; j < limits.length(); j++) {
                var i = in.bv(j);
                var equal = z.mkEq(z.mkSelect(old.data(), i), z.mkSelect(next.data(), i));
                clauses.add(z.mkAnd(z.mkBVULT(i, old.length()), z.mkNot(equal)));
            }
        }
        return clauses.isEmpty() ? z.mkFalse() : z.mkOr(clauses.toArray(BoolExpr[]::new));
    }

    // Minimize lexicographically across all explored path pairs for this shape.
    private static Model reduce(Query q, Inputs in, BoolExpr any) {
        Model best = q.solver.getModel();
        for (BitVecExpr cost : List.of(in.cells, in.magnitude)) {
            int lo = 0, hi = in.eval(best, cost);
            while (lo < hi) {
                int mid = lo + (hi - lo) / 2;
                Status status = q.check(q.z.mkAnd(any, q.z.mkBVULE(cost, in.bv(mid))));
                if (status == Status.UNKNOWN) return best;
                if (status == Status.SATISFIABLE) {
                    best = q.solver.getModel();
                    hi = in.eval(best, cost);
                } else lo = mid + 1;
            }
            any = q.z.mkAnd(any, q.z.mkEq(cost, in.bv(hi)));
        }
        return best;
    }

    private static Trace validate(Program program, Object[] args, Inputs in, Model model, Exit path) {
        Replay.Output actual = Replay.run(program.method(), args);
        var arrays = new TreeMap<Integer, int[]>();
        for (int i = 0; i < args.length; i++) if (in.args[i] instanceof Ref ref)
            arrays.put(i, in.read(model, path.heap().get(ref)));
        Integer value = path.result() == null ? null : in.eval(model, path.result());
        var predicted = new Replay.Output(value, path.exception(), arrays);
        if (predicted.difference(actual, true) != null)
            throw new IllegalStateException("Replay mismatch for " + program.name());
        return new Trace(path.lines(), path.condition().simplify().toString(), actual);
    }
}
