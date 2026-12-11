package com.example.enrollment.web;

import com.example.enrollment.domain.DropResult;
import com.example.enrollment.domain.EnrollResult;
import com.example.enrollment.domain.EnrollmentService;
import com.example.enrollment.domain.OfferingSnapshot;
import jakarta.validation.Valid;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Thin mapping layer: request -> service call -> result -> HTTP status. No business logic. */
@RestController
public class EnrollmentController {
    private final EnrollmentService service;

    public EnrollmentController(EnrollmentService service) {
        this.service = service;
    }

    @PostMapping("/offering/enrollments")
    public ResponseEntity<Map<String, Object>> enroll(@Valid @RequestBody EnrollRequest request) {
        EnrollResult result = service.enroll(request.learnerId());
        HttpStatus status = switch (result.status()) {
            case ENROLLED -> HttpStatus.CREATED;
            case WAITLISTED -> HttpStatus.ACCEPTED;
            case ALREADY_ENROLLED, ALREADY_WAITLISTED -> HttpStatus.OK;
            case PREREQUISITE_NOT_MET -> HttpStatus.UNPROCESSABLE_ENTITY;
            case UNKNOWN_LEARNER -> HttpStatus.NOT_FOUND;
        };
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("result", result.status().name());
        body.put("learnerId", request.learnerId());
        if (result.waitlistPosition() != null) {
            body.put("waitlistPosition", result.waitlistPosition());
        }
        return ResponseEntity.status(status).body(body);
    }

    @DeleteMapping("/offering/enrollments/{learnerId}")
    public ResponseEntity<Map<String, Object>> drop(@PathVariable String learnerId) {
        DropResult result = service.drop(learnerId);
        HttpStatus status = switch (result.status()) {
            case DROPPED, REMOVED_FROM_WAITLIST -> HttpStatus.OK;
            case NOT_ENROLLED -> HttpStatus.NOT_FOUND;
        };
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("result", result.status().name());
        body.put("learnerId", learnerId);
        body.put("promoted", result.promoted());
        body.put("removedIneligible", result.removedIneligible());
        return ResponseEntity.status(status).body(body);
    }

    @GetMapping("/offering")
    public ResponseEntity<Map<String, Object>> offering() {
        OfferingSnapshot snapshot = service.snapshot();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("capacity", snapshot.capacity());
        body.put("enrolled", snapshot.enrolled());
        body.put("waitlist", snapshot.waitlist());
        return ResponseEntity.ok(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> blankOrMissingLearnerId() {
        return invalidRequest("learnerId must not be blank");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> malformedBody() {
        return invalidRequest("request body must be JSON like {\"learnerId\": \"...\"}");
    }

    private static ResponseEntity<Map<String, Object>> invalidRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("result", "INVALID_REQUEST", "message", message));
    }
}
