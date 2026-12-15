public class OrderSum {
    public static int run(int[] a) {
        int sum = 0;
        for (int i = a.length - 1; i >= 0; i--) sum += a[i];
        return sum;
    }
}
