package com.example.enrollment.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.enrollment.config.JacksonConfig;
import com.example.enrollment.domain.EnrollmentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(EnrollmentController.class)
@Import(JacksonConfig.class)
class EnrollmentControllerEdgeCaseTest {
    @Autowired MockMvc mvc;
    @MockitoBean EnrollmentService service;

    private ResultActions enroll(String body) throws Exception {
        return mvc.perform(post("/offering/enrollments").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"learnerId\":123}", "{\"learnerId\":true}", "null", "[]", "\"x\"", "{\"learnerId\":null}"})
    void nonStringOrNonObjectBodiesReturn400WithResultCode(String body) throws Exception {
        enroll(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.result").value("INVALID_REQUEST"));
    }

    @Test
    void waitlistPositionIsOmittedFromJsonUnlessWaitlisted() throws Exception {
        org.mockito.Mockito.when(service.enroll("l-1"))
                .thenReturn(new com.example.enrollment.domain.EnrollResult(com.example.enrollment.domain.EnrollStatus.ENROLLED, null));
        enroll("{\"learnerId\":\"l-1\"}").andExpect(jsonPath("$.waitlistPosition").doesNotExist());
    }
}
