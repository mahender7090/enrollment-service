package com.example.enrollment.web;

import com.example.enrollment.domain.EnrollmentService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Skeleton only: request -> service -> result -> HTTP status mapping is not implemented yet. */
@RestController
public class EnrollmentController {
    private final EnrollmentService service;

    public EnrollmentController(EnrollmentService service) {
        this.service = service;
    }

    @PostMapping("/offering/enrollments")
    public ResponseEntity<Map<String, Object>> enroll(@RequestBody EnrollRequest request) {
        throw new UnsupportedOperationException("not implemented");
    }

    @DeleteMapping("/offering/enrollments/{learnerId}")
    public ResponseEntity<Map<String, Object>> drop(@PathVariable String learnerId) {
        throw new UnsupportedOperationException("not implemented");
    }

    @GetMapping("/offering")
    public ResponseEntity<Map<String, Object>> offering() {
        throw new UnsupportedOperationException("not implemented");
    }
}
