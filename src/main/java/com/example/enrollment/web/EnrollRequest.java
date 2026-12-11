package com.example.enrollment.web;

import jakarta.validation.constraints.NotBlank;

public record EnrollRequest(@NotBlank String learnerId) {
}
