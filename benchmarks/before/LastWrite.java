public class LastWrite {
    public static int run(int[] a) {
        if (a.length > 1) a[a.length-1] = 5;
        return 0;
    }
}
