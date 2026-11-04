package dev.jeeklee.loft.archfixture.shared;

/** Shared kernel type depending only on another shared type and the JDK. */
public final class FixtureSharedError extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final FixtureShared code;

    public FixtureSharedError(FixtureShared code) {
        super(code.value());
        this.code = code;
    }

    public FixtureShared code() {
        return code;
    }
}
