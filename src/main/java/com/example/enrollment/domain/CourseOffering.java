package com.example.enrollment.domain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** State of the single offering. Seats in use are derived from {@code enrolled.size()}. */
public class CourseOffering {
    final String id;
    final int capacity;
    final Set<String> prerequisiteCourseIds;
    final Set<String> enrolled = new LinkedHashSet<>();
    final List<String> waitlist = new ArrayList<>();

    public CourseOffering(String id, int capacity, Set<String> prerequisiteCourseIds) {
        if (capacity < 0) {
            throw new IllegalArgumentException("capacity must be >= 0 but was " + capacity);
        }
        this.id = id;
        this.capacity = capacity;
        this.prerequisiteCourseIds = Set.copyOf(prerequisiteCourseIds);
    }
}
