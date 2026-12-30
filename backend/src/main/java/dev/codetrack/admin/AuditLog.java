package dev.codetrack.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Append-only audit trail (audit_logs). There is no update or delete API. A failure to write an entry is logged but never breaks the admin action it describes. */
@Component
public class AuditLog {
    private static final Logger log = LoggerFactory.getLogger(AuditLog.class);
    private final JdbcClient db; private final ObjectMapper json;
    public AuditLog(JdbcClient db, ObjectMapper json) { this.db = db; this.json = json; }

    public void record(Long actorId, String action, String entityType, String entityId, Map<String, Object> details, String ip) {
        try {
            db.sql("INSERT INTO audit_logs(actor_user_id, action, entity_type, entity_id, details, ip_address) VALUES (?,?,?,?,?::jsonb,?)")
                    .param(actorId).param(action).param(entityType).param(entityId).param(json.writeValueAsString(details == null ? Map.of() : details)).param(ip).update();
        } catch (Exception e) { log.warn("Could not write audit entry {}: {}", action, e.getMessage()); }
    }
}
