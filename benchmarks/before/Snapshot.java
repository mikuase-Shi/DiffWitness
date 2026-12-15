public class Snapshot {
    public static int run(int[] a, int[] b) {
        if (a.length == 0 || b.length == 0) return 0;
        int x = a[0];
        b[0] = 0;
        b[0] = x + 1;
        return 1;
    }
}
