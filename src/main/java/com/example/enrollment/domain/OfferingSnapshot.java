package com.example.enrollment.domain;

import java.util.List;

/** Immutable copy of the offering state, in join order. */
public record OfferingSnapshot(int capacity, List<String> enrolled, List<String> waitlist) {
    public OfferingSnapshot {
        enrolled = List.copyOf(enrolled);
        waitlist = List.copyOf(waitlist);
    }
}
