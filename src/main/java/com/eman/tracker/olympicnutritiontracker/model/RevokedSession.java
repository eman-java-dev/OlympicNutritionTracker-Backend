package com.eman.tracker.olympicnutritiontracker.model;

import jakarta.persistence.*;

@Entity
@Table(name = "revoked_sessions", indexes = @Index(name = "expiry_idx", columnList = "expires_at"))
public class RevokedSession {
    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "expires_at", nullable = false)
    private long expiresAt;

    protected RevokedSession() {}

    public RevokedSession(String id, long expiresAt) {
        this.id = id;
        this.expiresAt = expiresAt;
    }
}
