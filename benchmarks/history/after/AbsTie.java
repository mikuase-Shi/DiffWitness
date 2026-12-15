// Two-element specialization of AbsoluteMax, see ../README.md.
public class AbsTie {
    public static int run(int x, int y) {
        int left = x < 0 ? -x : x;
        int right = y < 0 ? -y : y;
        if (right == left && y > x) return y;
        return right > left ? y : x;
    }
}
