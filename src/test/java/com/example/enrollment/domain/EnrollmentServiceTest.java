package com.example.enrollment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
        assertThat(s.enrolled()).doesNotContainAnyElementsOf(s.waitlist());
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
}
