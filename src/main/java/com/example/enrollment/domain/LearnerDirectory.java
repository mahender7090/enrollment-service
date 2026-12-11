package com.example.enrollment.domain;

import java.util.Optional;

/**
 * Source of truth for learner records. Promotion calls this again for every candidate
 * so eligibility reflects the learner's current record, never a copy taken at join time.
 */
@FunctionalInterface
public interface LearnerDirectory {
    Optional<Learner> find(String learnerId);
}
