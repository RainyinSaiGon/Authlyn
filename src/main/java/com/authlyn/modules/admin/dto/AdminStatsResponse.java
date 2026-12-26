package com.authlyn.modules.admin.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AdminStatsResponse(
        long users,
        long newUsersLast7Days,
        long organizations,
        long activeSessions,
        long signInsLast24Hours,
        List<DailySignIns> signInsByDay,
        List<RecentSignIn> recentSignIns
) {
    public record DailySignIns(LocalDate date, long count) {}

    public record RecentSignIn(UUID sessionId, UUID userId, String email, String displayName, Instant signedInAt) {}
}
