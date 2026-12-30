package dev.codetrack.phase6;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.codetrack.gamification.GamificationService;
import org.junit.jupiter.api.Test;

class Phase6Unit {
    @Test void levelsGrowQuadratically() {
        assertThat(GamificationService.levelFor(0)).isEqualTo(1);
        assertThat(GamificationService.levelFor(39)).isEqualTo(1);
        assertThat(GamificationService.levelFor(40)).isEqualTo(2);
        assertThat(GamificationService.levelFor(159)).isEqualTo(2);
        assertThat(GamificationService.levelFor(160)).isEqualTo(3);
        assertThat(GamificationService.levelFor(-5)).isEqualTo(1);
        for (int l = 1; l < 20; l++) assertThat(GamificationService.levelFor(GamificationService.xpAtLevel(l))).isEqualTo(l);
        assertThat(GamificationService.xpAtLevel(2)).isEqualTo(40);
    }

    @Test void xpByDifficulty() {
        assertThat(GamificationService.xpFor("EASY")).isEqualTo(10);
        assertThat(GamificationService.xpFor("MEDIUM")).isEqualTo(20);
        assertThat(GamificationService.xpFor("HARD")).isEqualTo(40);
        assertThat(GamificationService.xpFor(null)).isEqualTo(10);
    }

    @Test void geminiResponseParsing() throws Exception {
        var om = new ObjectMapper();
        assertThat(callExtract(om.readTree("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Hello \"},{\"text\":\"world\"}]}}]}"))).isEqualTo("Hello world");
        assertThat(callExtract(om.readTree("{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}"))).contains("declined");
        assertThat(callExtract(om.readTree("{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}"))).contains("declined");
        org.junit.jupiter.api.Assertions.assertThrows(dev.codetrack.mentor.AiModel.UnavailableException.class, () -> callExtract(om.readTree("{\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"STOP\"}]}")));
    }

    private static String callExtract(com.fasterxml.jackson.databind.JsonNode n) throws Exception {
        var m = Class.forName("dev.codetrack.mentor.GeminiClient").getDeclaredMethod("extract", com.fasterxml.jackson.databind.JsonNode.class);
        m.setAccessible(true);
        try { return (String) m.invoke(null, n); } catch (java.lang.reflect.InvocationTargetException e) { throw (Exception) e.getCause(); }
    }
}
