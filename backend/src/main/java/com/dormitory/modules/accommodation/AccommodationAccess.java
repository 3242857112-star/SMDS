package com.dormitory.modules.accommodation;

import java.util.Objects;

/** Adapter backed by the team's authentication and data-scope services. */
public interface AccommodationAccess {
    Actor currentActor();

    enum Role { ADMIN, DORM_MANAGER, STUDENT }

    record Actor(long id, Role role) {
        public Actor {
            if (id <= 0) throw new IllegalArgumentException("Invalid actor ID");
            Objects.requireNonNull(role);
        }
    }
}
