package com.example.enrollment.domain;

import java.util.List;
import java.util.Optional;

/** Outcome of a drop. {@code promoted} and {@code removedIneligible} are only set for DROPPED. */
public record DropResult(DropStatus status, Optional<String> promoted, List<String> removedIneligible) {
    public DropResult {
        removedIneligible = List.copyOf(removedIneligible);
    }
}
