package dev.codetrack.user;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Entity @Table(name = "users")
public class User {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private String email;
    @Column(name = "password_hash", nullable = false) private String passwordHash;
    @Column(name = "display_name", nullable = false) private String displayName;
    @Column(name = "avatar_url") private String avatarUrl;
    @Column(name = "email_verified", nullable = false) private boolean emailVerified;
    @Column(name = "auth_provider", nullable = false) private String authProvider = "LOCAL";
    @Column(name = "auth0_subject") private String auth0Subject;
    @Column(nullable = false) private boolean enabled = true;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"), inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();

    protected User() {}
    public User(String email, String passwordHash, String displayName) { this.email = email; this.passwordHash = passwordHash; this.displayName = displayName; }

    @PreUpdate void touch() { updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String h) { this.passwordHash = h; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String n) { this.displayName = n; }
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String u) { this.avatarUrl = u; }
    public boolean isEmailVerified() { return emailVerified; }
    public void setEmailVerified(boolean v) { this.emailVerified = v; }
    public boolean isEnabled() { return enabled; }
    public String getAuthProvider() { return authProvider; }
    public void setAuthProvider(String p) { this.authProvider = p; }
    public String getAuth0Subject() { return auth0Subject; }
    public void setAuth0Subject(String s) { this.auth0Subject = s; }
    public Instant getCreatedAt() { return createdAt; }
    public Set<Role> getRoles() { return roles; }
    public boolean isAdmin() { return roles.stream().anyMatch(r -> r.getName().equals("ADMIN")); }
}
