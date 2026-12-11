package com.example.enrollment.config;

import com.example.enrollment.domain.CourseOffering;
import com.example.enrollment.domain.EnrollmentService;
import com.example.enrollment.domain.Learner;
import com.example.enrollment.domain.LearnerDirectory;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Fixture data loaded at startup: one offering and a few learners. No endpoints create them. */
@Configuration
public class FixtureConfig {

    @Bean
    CourseOffering courseOffering() {
        return new CourseOffering("CS-201", 2, Set.of("CS-101"));
    }

    @Bean
    LearnerDirectory learnerDirectory() {
        Map<String, Learner> records = new ConcurrentHashMap<>();
        for (String id : new String[] {"l-1", "l-2", "l-3", "l-4"}) {
            records.put(id, new Learner(id, Set.of("CS-101")));
        }
        records.put("l-5", new Learner("l-5", Set.of())); // lacks the prerequisite
        return id -> Optional.ofNullable(records.get(id));
    }

    @Bean
    EnrollmentService enrollmentService(CourseOffering offering, LearnerDirectory learners) {
        return new EnrollmentService(offering, learners);
    }
}
