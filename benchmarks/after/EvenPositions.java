public class EvenPositions {
    public static int run(int[] a) {
        int sum = 0;
        for (int i = 0; i < a.length; i += 2) sum += a[i];
        return sum;
    }
}
