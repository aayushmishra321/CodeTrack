package dev.codetrack.auth;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Creates the first administrator from ADMIN_EMAIL / ADMIN_PASSWORD if absent. There is no default admin account. */
@Component
public class AdminBootstrap {
    private final AuthService auth; private final AuthProperties props;
    public AdminBootstrap(AuthService auth, AuthProperties props) { this.auth = auth; this.props = props; }

    @EventListener(ApplicationReadyEvent.class)
    public void run() {
        if (props.adminEmail() != null && !props.adminEmail().isBlank() && props.adminPassword() != null && !props.adminPassword().isBlank()) {
            auth.ensureAdmin(props.adminEmail(), props.adminPassword());
        }
    }
}
