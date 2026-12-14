package com.dormitory.foundation.support;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;

class CoursePasswordTest {
    @Test void bounds() {
        assertFalse(CourseOperator.validCoursePassword("a".repeat(5)));
        assertTrue(CourseOperator.validCoursePassword("a".repeat(6)));
        assertTrue(CourseOperator.validCoursePassword("a".repeat(64)));
        assertFalse(CourseOperator.validCoursePassword("a".repeat(65)));
        assertFalse(CourseOperator.validCoursePassword("abc123'"));
    }

    @Test void separateDatabaseCredentials() {
        assertFalse(CourseOperator.validSyntheticPassword("A".repeat(6), "A".repeat(6), "B".repeat(6)));
        assertFalse(CourseOperator.validSyntheticPassword("B".repeat(6), "A".repeat(6), "B".repeat(6)));
    }

    @Test void sharedSyntheticPasswordHasIndependentSalts() {
        var encoder = new BCryptPasswordEncoder();
        var hashes = new java.util.HashSet<String>();
        var shared = "X".repeat(6);
        for (int i = 0; i < 6; i++) {
            assertTrue(CourseOperator.validSyntheticPassword(shared, "A".repeat(6), "B".repeat(6)));
            var hash = encoder.encode(shared);
            assertTrue(hashes.add(hash));
            assertTrue(encoder.matches(shared, hash));
        }
    }
}
