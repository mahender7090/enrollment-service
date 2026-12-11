package com.example.enrollment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class EnrollmentServiceTest {
    private static final String PREREQ = "CS-101";

    private final Map<String, Learner> records = new ConcurrentHashMap<>();

    private EnrollmentService serviceWithCapacity(int capacity) {
        CourseOffering offering = new CourseOffering("CS-201", capacity, Set.of(PREREQ));
        return new EnrollmentService(offering, id -> Optional.ofNullable(records.get(id)));
    }

    private void eligible(String... ids) {
        for (String id : ids) records.put(id, new Learner(id, Set.of(PREREQ)));
    }

    private void ineligible(String... ids) {
        for (String id : ids) records.put(id, new Learner(id, Set.of()));
    }

    private static void assertInvariants(OfferingSnapshot s) {
        assertThat(s.capacity()).isGreaterThanOrEqualTo(0);
        assertThat(s.enrolled().size()).isLessThanOrEqualTo(s.capacity());
        assertThat(s.enrolled()).doesNotHaveDuplicates();
        assertThat(s.waitlist()).doesNotHaveDuplicates();
        assertThat(Collections.disjoint(s.enrolled(), s.waitlist())).as("learner in both enrolled and waitlist").isTrue();
    }

    // ---- enroll ----

    @Test
    void enrollTakesSeatWhenCapacityIsAvailable() {
        eligible("a");
        var service = serviceWithCapacity(2);

        assertThat(service.enroll("a").status()).isEqualTo(EnrollStatus.ENROLLED);

        assertThat(service.snapshot().enrolled()).containsExactly("a");
        assertThat(service.snapshot().waitlist()).isEmpty();
    }

    @Test
    void enrolledResultHasNoWaitlistPosition() {
        eligible("a");

        assertThat(serviceWithCapacity(1).enroll("a")).isEqualTo(new EnrollResult(EnrollStatus.ENROLLED, null));
    }

    @Test
    void enrollJoinsEndOfWaitlistWhenFull() {
        eligible("a", "b", "c");
        var service = serviceWithCapacity(1);
        service.enroll("a");

        assertThat(service.enroll("b")).isEqualTo(new EnrollResult(EnrollStatus.WAITLISTED, 1));
        assertThat(service.enroll("c")).isEqualTo(new EnrollResult(EnrollStatus.WAITLISTED, 2));

        assertThat(service.snapshot().enrolled()).containsExactly("a");
        assertThat(service.snapshot().waitlist()).containsExactly("b", "c");
    }

    @Test
    void duplicateEnrollReturnsAlreadyEnrolledWithoutStateChange() {
        eligible("a");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        var before = service.snapshot();

        assertThat(service.enroll("a").status()).isEqualTo(EnrollStatus.ALREADY_ENROLLED);

        assertThat(service.snapshot()).isEqualTo(before);
    }

    @Test
    void duplicateWaitlistJoinReturnsAlreadyWaitlistedWithoutStateChange() {
        eligible("a", "b");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        service.enroll("b");
        var before = service.snapshot();

        assertThat(service.enroll("b")).isEqualTo(new EnrollResult(EnrollStatus.ALREADY_WAITLISTED, 1));

        assertThat(service.snapshot()).isEqualTo(before);
    }

    @Test
    void unknownLearnerIsRejectedWithoutStateChange() {
        var service = serviceWithCapacity(1);
        var before = service.snapshot();

        assertThat(service.enroll("ghost").status()).isEqualTo(EnrollStatus.UNKNOWN_LEARNER);

        assertThat(service.snapshot()).isEqualTo(before);
    }

    @Test
    void learnerMissingPrerequisiteIsNeverEnrolledNorWaitlisted() {
        eligible("a");
        ineligible("x");
        var service = serviceWithCapacity(1);

        assertThat(service.enroll("x").status()).isEqualTo(EnrollStatus.PREREQUISITE_NOT_MET); // seat free
        service.enroll("a");
        assertThat(service.enroll("x").status()).isEqualTo(EnrollStatus.PREREQUISITE_NOT_MET); // full

        assertThat(service.snapshot().enrolled()).containsExactly("a");
        assertThat(service.snapshot().waitlist()).isEmpty();
    }

    @Test
    void capacityZeroWaitlistsEveryEligibleLearner() {
        eligible("a", "b");
        var service = serviceWithCapacity(0);

        assertThat(service.enroll("a").status()).isEqualTo(EnrollStatus.WAITLISTED);
        assertThat(service.enroll("b").status()).isEqualTo(EnrollStatus.WAITLISTED);

        assertThat(service.snapshot().enrolled()).isEmpty();
        assertThat(service.snapshot().waitlist()).containsExactly("a", "b");
    }

    @Test
    void negativeCapacityIsRejected() {
        assertThatThrownBy(() -> new CourseOffering("CS-201", -1, Set.of(PREREQ)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- drop and promotion ----

    @Test
    void dropPromotesEarliestEligibleLearner() {
        eligible("a", "b", "c", "d");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        service.enroll("b");
        service.enroll("c");
        service.enroll("d");

        DropResult result = service.drop("a");

        assertThat(result.status()).isEqualTo(DropStatus.DROPPED);
        assertThat(result.promoted()).isEqualTo("b");
        assertThat(result.removedIneligible()).isEmpty();
        assertThat(service.snapshot().enrolled()).containsExactly("b");
        assertThat(service.snapshot().waitlist()).containsExactly("c", "d");
    }

    @Test
    void dropSkipsAndRemovesIneligibleHeadThenPromotesNext() {
        eligible("a", "b", "c");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        service.enroll("b");
        service.enroll("c");
        ineligible("b"); // record corrected while b waits

        DropResult result = service.drop("a");

        assertThat(result.promoted()).isEqualTo("c");
        assertThat(result.removedIneligible()).containsExactly("b");
        assertThat(service.snapshot().enrolled()).containsExactly("c");
        assertThat(service.snapshot().waitlist()).isEmpty();
    }

    @Test
    void dropSkipsMultipleIneligibleLearnersInARow() {
        eligible("a", "b", "c", "d", "e");
        var service = serviceWithCapacity(1);
        for (String id : List.of("a", "b", "c", "d", "e")) service.enroll(id);
        ineligible("b", "c", "d");

        DropResult result = service.drop("a");

        assertThat(result.promoted()).isEqualTo("e");
        assertThat(result.removedIneligible()).containsExactly("b", "c", "d");
        assertThat(service.snapshot().enrolled()).containsExactly("e");
    }

    @Test
    void dropWithAllWaitlistedIneligibleLeavesSeatOpen() {
        eligible("a", "b", "c");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        service.enroll("b");
        service.enroll("c");
        ineligible("b", "c");

        DropResult result = service.drop("a");

        assertThat(result.status()).isEqualTo(DropStatus.DROPPED);
        assertThat(result.promoted()).isNull();
        assertThat(result.removedIneligible()).containsExactly("b", "c");
        assertThat(service.snapshot().enrolled()).isEmpty();
        assertThat(service.snapshot().waitlist()).isEmpty();
    }

    @Test
    void promotionRereadsLearnerRecordInsteadOfTrustingJoinTimeEligibility() {
        eligible("a", "b");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        assertThat(service.enroll("b").status()).isEqualTo(EnrollStatus.WAITLISTED);
        records.put("b", new Learner("b", Set.of())); // completed course revoked

        DropResult result = service.drop("a");

        assertThat(result.promoted()).isNull();
        assertThat(result.removedIneligible()).containsExactly("b");
    }

    @Test
    void promotionTreatsLearnerMissingFromRecordsAsIneligible() {
        eligible("a", "b");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        service.enroll("b");
        records.remove("b");

        DropResult result = service.drop("a");

        assertThat(result.promoted()).isNull();
        assertThat(result.removedIneligible()).containsExactly("b");
    }

    @Test
    void dropOfWaitlistedLearnerDoesNotPromote() {
        eligible("a", "b", "c");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        service.enroll("b");
        service.enroll("c");

        DropResult result = service.drop("b");

        assertThat(result.status()).isEqualTo(DropStatus.REMOVED_FROM_WAITLIST);
        assertThat(result.promoted()).isNull();
        assertThat(service.snapshot().enrolled()).containsExactly("a");
        assertThat(service.snapshot().waitlist()).containsExactly("c");
    }

    @Test
    void dropOfUnknownLearnerReturnsNotEnrolledWithoutStateChange() {
        eligible("a");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        var before = service.snapshot();

        DropResult result = service.drop("ghost");

        assertThat(result.status()).isEqualTo(DropStatus.NOT_ENROLLED);
        assertThat(result.promoted()).isNull();
        assertThat(result.removedIneligible()).isEmpty();

        assertThat(service.snapshot()).isEqualTo(before);
    }

    @Test
    void repeatedDropReturnsNotEnrolledAndDoesNotPromoteAgain() {
        eligible("a", "b", "c");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        service.enroll("b");
        service.enroll("c");
        service.drop("a");
        var before = service.snapshot();

        assertThat(service.drop("a").status()).isEqualTo(DropStatus.NOT_ENROLLED);

        assertThat(service.snapshot()).isEqualTo(before);
        assertThat(before.enrolled()).containsExactly("b");
    }

    @Test
    void droppedLearnerMayEnrollAgainAndJoinsBackOfQueue() {
        eligible("a", "b", "c");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        service.enroll("b");
        service.drop("a"); // b promoted

        assertThat(service.enroll("a").status()).isEqualTo(EnrollStatus.WAITLISTED);
        assertThat(service.enroll("c").status()).isEqualTo(EnrollStatus.WAITLISTED);

        assertThat(service.snapshot().waitlist()).containsExactly("a", "c");
    }

    @Test
    void invariantsHoldAcrossAMixedSequence() {
        eligible("a", "b", "c", "d");
        var service = serviceWithCapacity(2);
        for (String id : List.of("a", "b", "c", "d", "a", "ghost")) {
            service.enroll(id);
            assertInvariants(service.snapshot());
        }
        for (String id : List.of("a", "a", "c", "ghost", "d")) {
            service.drop(id);
            assertInvariants(service.snapshot());
        }
    }

    // ---- snapshot ----

    @Test
    void snapshotIsAnImmutableCopy() {
        eligible("a", "b");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        var snapshot = service.snapshot();

        service.enroll("b");

        assertThat(snapshot.waitlist()).isEmpty();
        assertThatThrownBy(() -> snapshot.enrolled().add("z"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    // ---- concurrency ----

    @Test
    void concurrentEnrollmentsNeverExceedCapacity() throws Exception {
        int threads = 50;
        int capacity = 10;
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            ids.add("l-" + i);
            eligible("l-" + i);
        }
        var service = serviceWithCapacity(capacity);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<EnrollStatus>> futures = new ArrayList<>();
        for (String id : ids) {
            futures.add(pool.submit(() -> {
                start.await();
                return service.enroll(id).status();
            }));
        }
        start.countDown();
        List<EnrollStatus> results = new ArrayList<>();
        for (Future<EnrollStatus> f : futures) results.add(f.get(10, TimeUnit.SECONDS));
        pool.shutdown();

        OfferingSnapshot s = service.snapshot();
        assertThat(s.enrolled()).hasSize(capacity);
        assertThat(s.waitlist()).hasSize(threads - capacity);
        assertThat(new HashSet<>(results)).containsExactlyInAnyOrder(EnrollStatus.ENROLLED, EnrollStatus.WAITLISTED);
        assertInvariants(s);
    }

    // ---- concurrency: races between operations ----

    /** Releases all tasks at once and returns their results; each task runs on its own thread. */
    private static <T> List<T> runConcurrently(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) results.add(f.get(10, TimeUnit.SECONDS));
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void sameLearnerEnrollingConcurrentlyIsEnrolledExactlyOnce() throws Exception {
        eligible("a");
        var service = serviceWithCapacity(5);
        List<Callable<EnrollStatus>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) tasks.add(() -> service.enroll("a").status());

        List<EnrollStatus> results = runConcurrently(tasks);

        assertThat(results).filteredOn(r -> r == EnrollStatus.ENROLLED).hasSize(1);
        assertThat(results).filteredOn(r -> r == EnrollStatus.ALREADY_ENROLLED).hasSize(19);
        assertThat(service.snapshot().enrolled()).containsExactly("a");
        assertThat(service.snapshot().waitlist()).isEmpty();
    }

    @Test
    void sameLearnerJoiningFullWaitlistConcurrentlyIsQueuedExactlyOnce() throws Exception {
        eligible("a", "b");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        List<Callable<EnrollStatus>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) tasks.add(() -> service.enroll("b").status());

        List<EnrollStatus> results = runConcurrently(tasks);

        assertThat(results).filteredOn(r -> r == EnrollStatus.WAITLISTED).hasSize(1);
        assertThat(results).filteredOn(r -> r == EnrollStatus.ALREADY_WAITLISTED).hasSize(19);
        assertThat(service.snapshot().waitlist()).containsExactly("b");
    }

    @Test
    void sameLearnerDroppingConcurrentlyIsDroppedOncePromotesOnceAndNeverOverfills() throws Exception {
        eligible("a", "b", "c");
        var service = serviceWithCapacity(1);
        service.enroll("a");
        service.enroll("b");
        service.enroll("c");
        List<Callable<DropResult>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) tasks.add(() -> service.drop("a"));

        List<DropResult> results = runConcurrently(tasks);

        assertThat(results).filteredOn(r -> r.status() == DropStatus.DROPPED).hasSize(1);
        assertThat(results).filteredOn(r -> r.status() == DropStatus.NOT_ENROLLED).hasSize(19);
        assertThat(results).filteredOn(r -> r.promoted() != null).extracting(DropResult::promoted).containsExactly("b");
        assertThat(service.snapshot().enrolled()).containsExactly("b");
        assertThat(service.snapshot().waitlist()).containsExactly("c");
    }

    /**
     * If drop (seat release + promotion) were not atomic with enroll, a new enroller could see the
     * freed seat before the head of the waitlist is promoted and take it. Whichever of the two runs
     * first, the waitlisted learner must hold the seat and the newcomer must queue behind them.
     */
    @Test
    void newEnrollerNeverTakesSeatFreedByDropAheadOfWaitlistHead() throws Exception {
        eligible("a", "b", "c");
        for (int i = 0; i < 200; i++) {
            var service = serviceWithCapacity(1);
            service.enroll("a");
            service.enroll("b"); // head of waitlist

            runConcurrently(List.<Callable<Object>>of(() -> service.drop("a"), () -> service.enroll("c")));

            OfferingSnapshot s = service.snapshot();
            assertThat(s.enrolled()).as("iteration %d", i).containsExactly("b");
            assertThat(s.waitlist()).as("iteration %d", i).containsExactly("c");
        }
    }

    @Test
    void concurrentDropsAndNewEnrollmentsPromoteWaitlistInFifoOrderBeforeNewcomers() throws Exception {
        int capacity = 5;
        var service = serviceWithCapacity(capacity);
        List<String> seated = new ArrayList<>();
        List<String> waiting = new ArrayList<>();
        for (int i = 0; i < capacity; i++) seated.add("s-" + i);
        for (int i = 0; i < 15; i++) waiting.add("w-" + i);
        List<String> newcomers = new ArrayList<>();
        for (int i = 0; i < 20; i++) newcomers.add("n-" + i);
        eligible(seated.toArray(String[]::new));
        eligible(waiting.toArray(String[]::new));
        eligible(newcomers.toArray(String[]::new));
        seated.forEach(service::enroll);
        waiting.forEach(service::enroll);

        List<Callable<Object>> tasks = new ArrayList<>();
        seated.forEach(id -> tasks.add(() -> service.drop(id)));
        newcomers.forEach(id -> tasks.add(() -> service.enroll(id)));
        runConcurrently(tasks);

        OfferingSnapshot s = service.snapshot();
        assertThat(s.enrolled()).containsExactlyInAnyOrderElementsOf(waiting.subList(0, capacity));
        assertThat(s.waitlist().subList(0, waiting.size() - capacity)).containsExactlyElementsOf(waiting.subList(capacity, waiting.size()));
        assertThat(s.waitlist().subList(waiting.size() - capacity, s.waitlist().size())).containsExactlyInAnyOrderElementsOf(newcomers);
        assertInvariants(s);
    }

    @Test
    void snapshotsTakenWhileOperationsRunAlwaysSatisfyInvariants() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 40; i++) ids.add("l-" + i);
        eligible(ids.toArray(String[]::new));
        var service = serviceWithCapacity(5);
        AtomicBoolean writing = new AtomicBoolean(true);
        List<Callable<Object>> tasks = new ArrayList<>();
        tasks.add(() -> {
            while (writing.get()) assertInvariants(service.snapshot());
            return null;
        });
        List<Callable<Object>> writers = new ArrayList<>();
        ids.forEach(id -> writers.add(() -> {
            service.enroll(id);
            service.drop(id);
            service.enroll(id);
            return null;
        }));
        tasks.addAll(writers);
        tasks.add(() -> {
            try {
                Thread.sleep(200);
            } finally {
                writing.set(false);
            }
            return null;
        });

        runConcurrently(tasks);

        assertInvariants(service.snapshot());
    }
}
