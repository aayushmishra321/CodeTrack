package dev.codetrack.mentor;

import java.util.List;

/** Port to the language model. GeminiClient is the only implementation; tests use a scripted fake. */
public interface AiModel {
    record Turn(String role, String text) {}   // role: "user" or "model"

    /** @return the model's text, never null. Implementations must not log prompts or code. */
    String generate(String systemInstruction, List<Turn> turns);

    class UnavailableException extends RuntimeException {
        public UnavailableException(String m) { super(m); }
        public UnavailableException(String m, Throwable c) { super(m, c); }
    }
}
