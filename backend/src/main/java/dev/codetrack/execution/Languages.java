package dev.codetrack.execution;

import java.util.Map;
import java.util.Set;

/** Supported languages (same keys as user_preferences.preferred_language) mapped to Judge0 CE 1.13 language ids. */
public final class Languages {
    private Languages() {}
    public static final Map<String, Integer> JUDGE0_IDS = Map.of("java", 62, "python", 71, "cpp", 54, "javascript", 63);
    public static final Set<String> ALL = JUDGE0_IDS.keySet();
    public static boolean supported(String l) { return l != null && JUDGE0_IDS.containsKey(l); }
}
