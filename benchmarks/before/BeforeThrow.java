public class BeforeThrow {
    public static int run(int[] a) {
        if (a.length > 0) a[0] = 8;
        return a[a.length];
    }
}
