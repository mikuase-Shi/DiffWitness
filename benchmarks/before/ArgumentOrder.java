public class ArgumentOrder {
    public static int run(int x, int y) {
        return fee(x, y);
    }
    static int fee(int n, int k) { return n + 2 * k; }
}
