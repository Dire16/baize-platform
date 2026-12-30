package com.baize.security;

import java.time.Instant;
import java.time.format.DateTimeParseException;

/** Temporary access must have an unambiguous end time. Permanent access uses the ordinary policy. */
public final class TemporaryGrant {
    private TemporaryGrant() {}

    public static boolean active(Object expiresAt, Instant now) {
        if (!(expiresAt instanceof String timestamp)) return false;
        try {
            return Instant.parse(timestamp.strip()).isAfter(now);
        } catch (DateTimeParseException invalid) {
            return false;
        }
    }
}
