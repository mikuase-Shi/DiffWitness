public class Eligibility {
    public static int run(int age, int balance) {
        if (age >= 18 && balance >= 100) return 1;
        return 0;
    }
}
