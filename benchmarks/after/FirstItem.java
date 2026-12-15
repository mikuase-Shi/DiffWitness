public class FirstItem {
    public static int run(int[] a) {
        int sum = 0;
        for (int i = 1; i < a.length; i++) sum += a[i];
        return sum;
    }
}
