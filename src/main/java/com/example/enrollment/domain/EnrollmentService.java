package com.example.enrollment.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Enroll, drop and FIFO waitlist promotion for one offering. The offering's lock guards every
 * operation, so each check-then-act (including the whole drop + promotion) is atomic.
 */
public class EnrollmentService {
    private final CourseOffering offering;
    private final LearnerDirectory learners;

    public EnrollmentService(CourseOffering offering, LearnerDirectory learners) {
        this.offering = Objects.requireNonNull(offering, "offering");
        this.learners = Objects.requireNonNull(learners, "learners");
    }

    public EnrollResult enroll(String learnerId) {
        Objects.requireNonNull(learnerId, "learnerId");
        ReentrantLock lock = offering.lock;
        lock.lock();
        try {
            Optional<Learner> learner = learners.find(learnerId);
            if (learner.isEmpty()) {
                return new EnrollResult(EnrollStatus.UNKNOWN_LEARNER, null);
            }
            if (!isEligible(learner.get())) {
                return new EnrollResult(EnrollStatus.PREREQUISITE_NOT_MET, null);
            }
            if (offering.enrolled.contains(learnerId)) {
                return new EnrollResult(EnrollStatus.ALREADY_ENROLLED, null);
            }
            int index = offering.waitlist.indexOf(learnerId);
            if (index >= 0) {
                return new EnrollResult(EnrollStatus.ALREADY_WAITLISTED, index + 1);
            }
            // The waitlist is empty whenever a seat is free (promotion drains it), so a newcomer
            // can never jump the queue; the explicit check keeps that guarantee local.
            if (offering.enrolled.size() < offering.capacity && offering.waitlist.isEmpty()) {
                offering.enrolled.add(learnerId);
                return new EnrollResult(EnrollStatus.ENROLLED, null);
            }
            offering.waitlist.add(learnerId);
            return new EnrollResult(EnrollStatus.WAITLISTED, offering.waitlist.size());
        } finally {
            lock.unlock();
        }
    }

    public DropResult drop(String learnerId) {
        Objects.requireNonNull(learnerId, "learnerId");
        ReentrantLock lock = offering.lock;
        lock.lock();
        try {
            if (offering.enrolled.remove(learnerId)) {
                return promoteFromWaitlist();
            }
            if (offering.waitlist.remove(learnerId)) {
                return new DropResult(DropStatus.REMOVED_FROM_WAITLIST, null, List.of());
            }
            return new DropResult(DropStatus.NOT_ENROLLED, null, List.of());
        } finally {
            lock.unlock();
        }
    }

    public OfferingSnapshot snapshot() {
        ReentrantLock lock = offering.lock;
        lock.lock();
        try {
            return new OfferingSnapshot(offering.capacity, new ArrayList<>(offering.enrolled), offering.waitlist);
        } finally {
            lock.unlock();
        }
    }

    /** FIFO skip-and-remove promotion. Caller must hold the lock. */
    private DropResult promoteFromWaitlist() {
        String promoted = null;
        List<String> removedIneligible = new ArrayList<>();
        while (offering.enrolled.size() < offering.capacity && !offering.waitlist.isEmpty()) {
            String head = offering.waitlist.remove(0);
            // Re-read the current record: eligibility may have changed while waiting.
            boolean eligible = learners.find(head).filter(this::isEligible).isPresent();
            if (eligible) {
                offering.enrolled.add(head);
                promoted = head;
            } else {
                removedIneligible.add(head);
            }
        }
        return new DropResult(DropStatus.DROPPED, promoted, removedIneligible);
    }

    private boolean isEligible(Learner learner) {
        return learner.completedCourseIds().containsAll(offering.prerequisiteCourseIds);
    }
}
