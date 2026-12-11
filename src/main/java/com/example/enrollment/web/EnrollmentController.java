package com.example.enrollment.web;

import com.example.enrollment.domain.DropResult;
import com.example.enrollment.domain.DropStatus;
import com.example.enrollment.domain.EnrollResult;
import com.example.enrollment.domain.EnrollStatus;
import com.example.enrollment.domain.EnrollmentService;
import com.example.enrollment.domain.OfferingSnapshot;
import jakarta.validation.Valid;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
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
    public ResponseEntity<EnrollResponse> enroll(@Valid @RequestBody EnrollRequest request) {
        EnrollResult result = service.enroll(request.learnerId());
        HttpStatus status = switch (result.status()) {
            case ENROLLED -> HttpStatus.CREATED;
            case WAITLISTED -> HttpStatus.ACCEPTED;
            case ALREADY_ENROLLED, ALREADY_WAITLISTED -> HttpStatus.OK;
            case PREREQUISITE_NOT_MET -> HttpStatus.UNPROCESSABLE_ENTITY;
            case UNKNOWN_LEARNER -> HttpStatus.NOT_FOUND;
        };
        return ResponseEntity.status(status)
                .body(new EnrollResponse(result.status(), request.learnerId(), result.waitlistPosition()));
    }

    @DeleteMapping("/offering/enrollments/{learnerId}")
    public ResponseEntity<DropResponse> drop(@PathVariable String learnerId) {
        DropResult result = service.drop(learnerId);
        HttpStatus status = switch (result.status()) {
            case DROPPED, REMOVED_FROM_WAITLIST -> HttpStatus.OK;
            case NOT_ENROLLED -> HttpStatus.NOT_FOUND;
        };
        return ResponseEntity.status(status)
                .body(new DropResponse(result.status(), learnerId, result.promoted(), result.removedIneligible()));
    }

    @GetMapping("/offering")
    public ResponseEntity<OfferingResponse> offering() {
        OfferingSnapshot snapshot = service.snapshot();
        return ResponseEntity.ok(new OfferingResponse(snapshot.capacity(), snapshot.enrolled(), snapshot.waitlist()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> blankOrMissingLearnerId() {
        return invalidRequest("learnerId must not be blank");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> malformedBody() {
        return invalidRequest("request body must be JSON like {\"learnerId\": \"...\"}");
    }

    private static ResponseEntity<ErrorResponse> invalidRequest(String message) {
        return ResponseEntity.badRequest().body(new ErrorResponse("INVALID_REQUEST", message));
    }

    /** {@code waitlistPosition} is omitted from the JSON unless the learner is waitlisted. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EnrollResponse(EnrollStatus result, String learnerId, Integer waitlistPosition) {
    }

    /** {@code promoted} is serialized as null and {@code removedIneligible} as [] when not relevant. */
    public record DropResponse(DropStatus result, String learnerId, String promoted, List<String> removedIneligible) {
    }

    public record OfferingResponse(int capacity, List<String> enrolled, List<String> waitlist) {
    }

    public record ErrorResponse(String result, String message) {
    }
}
