// Restrict the memoized recurrence to a small nonnegative domain.
public class FibZero {
    public static int run(int n) {
        if (n < 0 || n > 5) return -1;
        if (n <= 2) return 1;
        return run(n - 1) + run(n - 2);
    }
}
