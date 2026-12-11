package com.example.enrollment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class EnrollmentServiceHardeningTest {
    private static final LearnerDirectory ALL_ELIGIBLE = id -> Optional.of(new Learner(id, Set.of("CS-101")));

    @Test
    void nullLearnerIdIsRejectedExplicitly() {
        var service = new EnrollmentService(new CourseOffering("CS-201", 1, Set.of("CS-101")), ALL_ELIGIBLE);

        assertThatThrownBy(() -> service.enroll(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> service.drop(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void serviceInstancesSharingAnOfferingShareItsLockSoCapacityIsNeverExceeded() throws Exception {
        for (int round = 0; round < 50; round++) {
            var offering = new CourseOffering("CS-201", 5, Set.of("CS-101"));
            var first = new EnrollmentService(offering, ALL_ELIGIBLE);
            var second = new EnrollmentService(offering, ALL_ELIGIBLE);
            List<Callable<EnrollResult>> tasks = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                String id = "l-" + i;
                tasks.add(() -> (Integer.parseInt(id.substring(2)) % 2 == 0 ? first : second).enroll(id));
            }

            ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
            CountDownLatch start = new CountDownLatch(1);
            List<Future<EnrollResult>> futures = new ArrayList<>();
            for (Callable<EnrollResult> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            for (Future<EnrollResult> f : futures) f.get(10, TimeUnit.SECONDS);
            pool.shutdownNow();

            OfferingSnapshot s = first.snapshot();
            assertThat(s.enrolled()).as("round %d", round).hasSize(5);
            assertThat(s.waitlist()).as("round %d", round).hasSize(35);
        }
    }
}
