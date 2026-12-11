package com.example.enrollment.domain;

/**
 * Outcome of an enroll request. {@code waitlistPosition} is 1-based and only set for
 * WAITLISTED and ALREADY_WAITLISTED; it is null for every other status.
 */
public record EnrollResult(EnrollStatus status, Integer waitlistPosition) {
}
