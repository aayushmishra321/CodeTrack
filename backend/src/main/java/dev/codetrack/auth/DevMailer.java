package dev.codetrack.auth;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DevMailer implements Mailer {
    public record Mail(String to, String subject, String body) {}
    private static final Logger log = LoggerFactory.getLogger(DevMailer.class);
    private final List<Mail> sent = new CopyOnWriteArrayList<>();

    @Override public void send(String to, String subject, String body) {
        log.info("[DEV MAIL] to={} subject={}", to, subject);   // body (contains tokens) is intentionally not logged
        sent.add(new Mail(to, subject, body));
        if (sent.size() > 100) sent.remove(0);
    }
    public List<Mail> sent() { return sent; }
}
