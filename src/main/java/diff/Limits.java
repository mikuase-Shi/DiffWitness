package diff;

/** Limits are part of the analysis result, not hidden assumptions. */
public record Limits(int bound, int length, int loops, int calls, int paths,
                     int timeout, boolean aliases, boolean mutations) {
    static Limits defaults() { return new Limits(10000, 4, 8, 4, 128, 2000, true, true); }

    public Limits {
        if (bound < 0 || bound > 1000000 || length < 0 || length > 20 || loops < 0 || loops > 256
                || calls < 0 || calls > 32 || paths < 1 || paths > 512 || timeout < 1 || timeout > 60000)
            throw new IllegalArgumentException("Bounds outside supported range. See --help.");
    }
}
