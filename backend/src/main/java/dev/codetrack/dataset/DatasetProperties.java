package dev.codetrack.dataset;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param sourceDir  local clone of the dataset repo (kept OUTSIDE this repo)
 * @param gitUrl     optional; when set the importer clones/pulls it into sourceDir
 * @param autoPull   pull before every scheduled/admin sync
 * @param syncCron   Spring cron for scheduled incremental sync; "-" disables
 * @param runOnStartup  run a full import at startup (CLI / first boot)
 */
@ConfigurationProperties("codetrack.dataset")
public record DatasetProperties(Path sourceDir, String gitUrl, boolean autoPull, String syncCron, boolean runOnStartup) {
    public DatasetProperties {
        if (syncCron == null || syncCron.isBlank()) syncCron = "-";
    }
}
