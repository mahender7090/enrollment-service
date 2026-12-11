package com.example.enrollment.domain;

import java.util.List;

/**
 * Outcome of a drop. {@code promoted} is the learner moved into the freed seat, or null when
 * there is none (or the status is not DROPPED). {@code removedIneligible} is empty when none apply.
 */
public record DropResult(DropStatus status, String promoted, List<String> removedIneligible) {
    public DropResult {
        removedIneligible = List.copyOf(removedIneligible);
    }
}
