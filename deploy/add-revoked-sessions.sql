-- Apply before starting the API with schema validation. No raw bearer tokens are stored.
CREATE TABLE IF NOT EXISTS revoked_sessions (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    expires_at BIGINT NOT NULL,
    INDEX expiry_idx (expires_at)
);
