package diff;

import com.microsoft.z3.*;
import java.util.*;

/** Scope a solver to one partition of the input alias relation. */
final class Query {
    final Context z;
    final Solver solver;
    final Set<String> warnings;
    int checks;

    Query(Inputs input, Limits limits, Set<String> warnings) {
        z = input.z;
        solver = z.mkSolver();
        var params = z.mkParams();
        params.add("timeout", limits.timeout());
        solver.setParameters(params);
        solver.add(input.domain.toArray(BoolExpr[]::new));
        this.warnings = warnings;
    }

    boolean sat(BoolExpr predicate) {
        return check(predicate) == Status.SATISFIABLE;
    }

    // Optional explanation queries cannot invalidate an already verified minimum.
    Status probe(BoolExpr predicate) {
        checks++;
        return solver.check(predicate);
    }

    Status check(BoolExpr predicate) {
        Status status = probe(predicate);
        if (status == Status.UNKNOWN) warnings.add("Z3: " + solver.getReasonUnknown());
        return status;
    }
}
