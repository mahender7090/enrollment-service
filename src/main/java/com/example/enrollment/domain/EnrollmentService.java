package com.example.enrollment.domain;

import java.util.concurrent.locks.ReentrantLock;

/** Skeleton only: behavior is intentionally not implemented yet (tests come first). */
public class EnrollmentService {
    private final CourseOffering offering;
    private final LearnerDirectory learners;
    private final ReentrantLock lock = new ReentrantLock();

    public EnrollmentService(CourseOffering offering, LearnerDirectory learners) {
        this.offering = offering;
        this.learners = learners;
    }

    public EnrollResult enroll(String learnerId) {
        throw new UnsupportedOperationException("not implemented");
    }

    public DropResult drop(String learnerId) {
        throw new UnsupportedOperationException("not implemented");
    }

    public OfferingSnapshot snapshot() {
        throw new UnsupportedOperationException("not implemented");
    }
}
