package com.example.enrollment.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.enrollment.domain.DropResult;
import com.example.enrollment.domain.DropStatus;
import com.example.enrollment.domain.EnrollResult;
import com.example.enrollment.domain.EnrollStatus;
import com.example.enrollment.domain.EnrollmentService;
import com.example.enrollment.domain.OfferingSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** HTTP status mapping only; business rules are covered by the domain tests. */
@WebMvcTest(EnrollmentController.class)
class EnrollmentControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean EnrollmentService service;

    private ResultActions enroll(String body) throws Exception {
        return mvc.perform(post("/offering/enrollments").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions enrollAs(String learnerId, EnrollStatus status) throws Exception {
        when(service.enroll(learnerId)).thenReturn(new EnrollResult(status, null));
        return enroll("{\"learnerId\":\"" + learnerId + "\"}");
    }

    @Test
    void enrolledReturns201() throws Exception {
        enrollAs("l-1", EnrollStatus.ENROLLED).andExpect(status().isCreated()).andExpect(jsonPath("$.result").value("ENROLLED"));
    }

    @Test
    void waitlistedReturns202() throws Exception {
        enrollAs("l-1", EnrollStatus.WAITLISTED).andExpect(status().isAccepted()).andExpect(jsonPath("$.result").value("WAITLISTED"));
    }

    @Test
    void waitlistedResponseIncludesPosition() throws Exception {
        when(service.enroll("l-9")).thenReturn(new EnrollResult(EnrollStatus.WAITLISTED, 3));
        enroll("{\"learnerId\":\"l-9\"}").andExpect(jsonPath("$.waitlistPosition").value(3));
    }

    @Test
    void alreadyEnrolledReturns200() throws Exception {
        enrollAs("l-1", EnrollStatus.ALREADY_ENROLLED).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("ALREADY_ENROLLED"));
    }

    @Test
    void alreadyWaitlistedReturns200() throws Exception {
        enrollAs("l-1", EnrollStatus.ALREADY_WAITLISTED).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("ALREADY_WAITLISTED"));
    }

    @Test
    void prerequisiteNotMetReturns422() throws Exception {
        enrollAs("l-5", EnrollStatus.PREREQUISITE_NOT_MET).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.result").value("PREREQUISITE_NOT_MET"));
    }

    @Test
    void unknownLearnerReturns404() throws Exception {
        enrollAs("ghost", EnrollStatus.UNKNOWN_LEARNER).andExpect(status().isNotFound()).andExpect(jsonPath("$.result").value("UNKNOWN_LEARNER"));
    }

    @Test
    void blankLearnerIdReturns400() throws Exception {
        enroll("{\"learnerId\":\"  \"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.result").value("INVALID_REQUEST"));
    }

    @Test
    void missingLearnerIdReturns400() throws Exception {
        enroll("{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.result").value("INVALID_REQUEST"));
    }

    @Test
    void malformedJsonReturns400() throws Exception {
        enroll("{not json").andExpect(status().isBadRequest()).andExpect(jsonPath("$.result").value("INVALID_REQUEST"));
    }

    @Test
    void droppedReturns200WithPromotedAndRemovedLearners() throws Exception {
        when(service.drop("l-1")).thenReturn(new DropResult(DropStatus.DROPPED, "l-4", List.of("l-2", "l-3")));
        mvc.perform(delete("/offering/enrollments/l-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("DROPPED"))
                .andExpect(jsonPath("$.promoted").value("l-4"))
                .andExpect(jsonPath("$.removedIneligible[0]").value("l-2"));
    }

    @Test
    void removedFromWaitlistReturns200() throws Exception {
        when(service.drop("l-9")).thenReturn(new DropResult(DropStatus.REMOVED_FROM_WAITLIST, null, List.of()));
        mvc.perform(delete("/offering/enrollments/l-9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("REMOVED_FROM_WAITLIST"));
    }

    @Test
    void notEnrolledReturns404() throws Exception {
        when(service.drop("l-1")).thenReturn(new DropResult(DropStatus.NOT_ENROLLED, null, List.of()));
        mvc.perform(delete("/offering/enrollments/l-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.result").value("NOT_ENROLLED"));
    }

    @Test
    void getOfferingReturnsCapacityEnrolledAndWaitlist() throws Exception {
        when(service.snapshot()).thenReturn(new OfferingSnapshot(2, List.of("l-1"), List.of("l-2")));
        mvc.perform(get("/offering"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(2))
                .andExpect(jsonPath("$.enrolled[0]").value("l-1"))
                .andExpect(jsonPath("$.waitlist[0]").value("l-2"));
    }
}
