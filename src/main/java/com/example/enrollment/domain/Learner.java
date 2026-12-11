package com.example.enrollment.domain;

import java.util.Set;

/** A learner's current record. Immutable; a correction is a new record. */
public record Learner(String id, Set<String> completedCourseIds) {
    public Learner {
        completedCourseIds = Set.copyOf(completedCourseIds);
    }
}
