package com.moviematch.moviematch.sessionmodels;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;



@Entity
@Table(name="sessionInformation")
public class SessionInformation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long uid;

    @NotBlank(message ="Title is Required")
    @Size(max = 1000)
    private String sessionTitle;

    @Size(max = 1000, message = "Optional: Describe the movie, or Reasons to vote")
    private String sessionBlurb;

    @Column(name = "session_ended", nullable = false)
    private boolean sessionEnded;

    @Column(name = "winning_movie", nullable = true)
    private Long winningMovie;

    // The user (users.uid) who created this session. They are its HOST.
    // Null for sessions created before hosts existed.
    private Integer hostId;

    // Short code (like K7P2QX) that lets anyone join the session from the Sessions page.
    // Made the first time the host opens the invite page. See sessioncontrollers/JoinCodes.
    @Column(name = "join_code", length = 12)
    private String joinCode;

    public SessionInformation(){

    }
    public SessionInformation(String sessionTitle, String sessionBlurb, boolean sessionEnded, Long winningMovie) {
        this.sessionTitle = sessionTitle;
        this.sessionBlurb = sessionBlurb;
        this.sessionEnded = sessionEnded;
        this.winningMovie = winningMovie;
    }

    public long getUid() {
        return uid;
    }

    public void setUid(long uid) {
        this.uid = uid;
    }

    public String getSessionTitle() {
        return sessionTitle;
    }

    public void setSessionTitle(String sessionTitle) {
        this.sessionTitle = sessionTitle;
    }

    public String getSessionBlurb() {
        return sessionBlurb;
    }

    public void setSessionBlurb(String sessionBlurb) {
        this.sessionBlurb = sessionBlurb;
    }

    public Integer getHostId() {
        return hostId;
    }

    public void setHostId(Integer hostId) {
        this.hostId = hostId;
    }

    public boolean getSessionEnded() {
        return sessionEnded;
    }
    public void setSessionEnded(boolean sessionEnded) {
        this.sessionEnded = sessionEnded;
    }
    public Long getWinningMovie() {
        return winningMovie;
    }
    public void setWinningMovie(Long winningMovie) {
        this.winningMovie = winningMovie;
    }

    public String getJoinCode() {
        return joinCode;
    }

    public void setJoinCode(String joinCode) {
        this.joinCode = joinCode;
    }

    // True if this user is the host of the session.
    public boolean isHostedBy(Integer userId) {
        return hostId != null && hostId.equals(userId);
    }

    // Only the host can edit, delete or reset votes.
    // Old sessions made before we saved hosts have no host, so nobody can manage those.
    public boolean canBeManagedBy(Integer userId) {
        return isHostedBy(userId);
    }
}
