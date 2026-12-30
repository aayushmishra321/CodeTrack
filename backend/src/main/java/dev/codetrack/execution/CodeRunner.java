package dev.codetrack.execution;

/** Port to the sandbox. The only implementation talks to Judge0; tests substitute a fake. Code is NEVER executed inside the Spring process. */
public interface CodeRunner {
    record Limits(int timeMs, int memoryKb) {}

    /**
     * @param outcome   normalised: OK, TIME_LIMIT, MEMORY_LIMIT, COMPILE_ERROR, RUNTIME_ERROR, INTERNAL_ERROR
     * @param stdout    program output (truncated by the caller before it is stored or returned)
     * @param message   compiler output / stderr / sandbox message, already merged for display
     */
    record Result(String outcome, String stdout, String message, Integer timeMs, Integer memoryKb) {
        public boolean ok() { return "OK".equals(outcome); }
    }

    Result run(String language, String source, String stdin, Limits limits);

    /** Thrown when the sandbox cannot be reached or answers nonsense; surfaces as 503, never as a verdict on the user's code. */
    class UnavailableException extends RuntimeException {
        public UnavailableException(String m, Throwable cause) { super(m, cause); }
        public UnavailableException(String m) { super(m); }
    }
}
