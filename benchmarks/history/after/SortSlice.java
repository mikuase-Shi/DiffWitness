// Isolate the insertion pass on a suffix starting at offset 1.
public class SortSlice {
    public static void run(int[] a) {
        if (a.length < 2 || a.length > 3) return;
        int lower = 1;
        for (int pos = lower; pos < a.length; pos++) {
            int key = a[pos];
            int hole = pos;
            while (hole > lower && key < a[hole - 1]) {
                a[hole] = a[hole - 1];
                hole--;
            }
            a[hole] = key;
        }
    }
}
