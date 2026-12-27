package com.eman.tracker.olympicnutritiontracker.repository;

import com.eman.tracker.olympicnutritiontracker.model.RevokedSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface RevokedSessionRepository extends JpaRepository<RevokedSession, String> {
    @Modifying
    @Query("delete from RevokedSession s where s.expiresAt <= :now")
    void purgeExpired(long now);
}
