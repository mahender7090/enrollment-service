package com.example.enrollment.domain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

/**
 * State of the single offering. Seats in use are derived from {@code enrolled.size()}.
 *
 * <p>{@code enrolled} and {@code waitlist} are guarded by {@code lock}, which lives here (not in the
 * service) so every service instance sharing this offering also shares its lock.
 */
public class CourseOffering {
    final String id;
    final int capacity;
    final Set<String> prerequisiteCourseIds;
    final ReentrantLock lock = new ReentrantLock();
    /** Guarded by {@link #lock}. */
    final Set<String> enrolled = new LinkedHashSet<>();
    /** Guarded by {@link #lock}; FIFO, head first. */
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
