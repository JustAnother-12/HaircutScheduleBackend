package com.j2ee.HaircutSchedule.dto.response;

import lombok.Builder;

import java.time.Instant;
import java.time.OffsetDateTime;

@Builder
public record SessionResponse(
        Integer id,
        Integer userId,
        OffsetDateTime lastActivityAt,
        OffsetDateTime expiredAt,
        OffsetDateTime revokedAt,
        OffsetDateTime createdAt
) {}
