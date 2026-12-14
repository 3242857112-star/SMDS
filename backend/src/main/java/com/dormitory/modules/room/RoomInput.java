package com.dormitory.modules.room;

import jakarta.validation.constraints.*;

public record RoomInput(@NotBlank @Size(max = 20) String roomNo,
                        @NotNull @Min(-5) @Max(100) Integer floorNo,
                        @NotNull @Pattern(regexp = "STANDARD|ACCESSIBLE") String roomType,
                        @NotNull @Min(1) @Max(16) Integer capacity) {}
