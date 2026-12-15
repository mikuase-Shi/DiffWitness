public class Total {
    public static int sum(int[] values) {
        int s = 0;
        for (int i = values.length - 1; i >= 0; i--) s += values[i];
        return s;
    }
}
