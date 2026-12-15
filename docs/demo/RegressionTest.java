import static org.junit.jupiter.api.Assertions.*;

public class RegressionTest {
    @org.junit.jupiter.api.Test
    void preservesBaselineBehavior() {
        int[] arg0 = new int[]{1};
        int[] arg1 = arg0;
        int actual = assertDoesNotThrow(() -> Buffer.adjust(arg0, arg1));
        assertEquals(1, actual);
        assertArrayEquals(new int[]{2}, arg0);
    }
}
