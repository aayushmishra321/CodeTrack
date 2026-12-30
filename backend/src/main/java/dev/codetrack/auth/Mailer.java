package dev.codetrack.auth;

/** Outbound email. No SMTP is configured yet: DevMailer logs and keeps messages in memory (never use as-is in production). */
public interface Mailer {
    void send(String to, String subject, String body);
}
