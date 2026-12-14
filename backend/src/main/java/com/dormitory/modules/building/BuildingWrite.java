package com.dormitory.modules.building;

import java.time.LocalDateTime;

final class BuildingWrite {
    Long id;
    final String code;
    final String name;
    final String address;
    final long managerId;
    final LocalDateTime now;

    BuildingWrite(Long id, BuildingController.Request request, long managerId, LocalDateTime now) {
        this.id = id;
        this.code = request.code().trim();
        this.name = request.name().trim();
        this.address = request.address().trim();
        this.managerId = managerId;
        this.now = now;
    }
}
