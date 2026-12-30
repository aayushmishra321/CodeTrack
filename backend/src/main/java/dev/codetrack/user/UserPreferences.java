package dev.codetrack.user;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity @Table(name = "user_preferences")
public class UserPreferences {
    @Id @Column(name = "user_id") private Long userId;
    @Column(name = "preferred_language", nullable = false) private String preferredLanguage = "java";
    @JdbcTypeCode(SqlTypes.SMALLINT) @Column(name = "daily_goal", nullable = false) private Integer dailyGoal = 2;
    @Column(name = "time_zone", nullable = false) private String timeZone = "UTC";
    @Column(name = "interview_date") private LocalDate interviewDate;
    @Column(name = "profile_public", nullable = false) private boolean profilePublic;
    @Column(name = "leaderboard_opt_in", nullable = false) private boolean leaderboardOptIn;
    @Column(nullable = false) private String theme = "system";
    @Column(name = "notify_email", nullable = false) private boolean notifyEmail;
    @Column(name = "notify_daily_challenge", nullable = false) private boolean notifyDailyChallenge;
    @Column(name = "skill_level", nullable = false) private String skillLevel = "BEGINNER";
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    protected UserPreferences() {}
    public UserPreferences(Long userId) { this.userId = userId; }
    @PreUpdate void touch() { updatedAt = Instant.now(); }

    public Long getUserId() { return userId; }
    public String getPreferredLanguage() { return preferredLanguage; }
    public void setPreferredLanguage(String v) { preferredLanguage = v; }
    public Integer getDailyGoal() { return dailyGoal; }
    public void setDailyGoal(Integer v) { dailyGoal = v; }
    public String getTimeZone() { return timeZone; }
    public void setTimeZone(String v) { timeZone = v; }
    public LocalDate getInterviewDate() { return interviewDate; }
    public void setInterviewDate(LocalDate v) { interviewDate = v; }
    public boolean isProfilePublic() { return profilePublic; }
    public void setProfilePublic(boolean v) { profilePublic = v; }
    public boolean isLeaderboardOptIn() { return leaderboardOptIn; }
    public void setLeaderboardOptIn(boolean v) { leaderboardOptIn = v; }
    public String getTheme() { return theme; }
    public void setTheme(String v) { theme = v; }
    public boolean isNotifyEmail() { return notifyEmail; }
    public void setNotifyEmail(boolean v) { notifyEmail = v; }
    public boolean isNotifyDailyChallenge() { return notifyDailyChallenge; }
    public void setNotifyDailyChallenge(boolean v) { notifyDailyChallenge = v; }
    public String getSkillLevel() { return skillLevel; }
    public void setSkillLevel(String v) { skillLevel = v; }
}
