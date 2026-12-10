package com.dormitory.security;

import java.io.Serializable;
import com.dormitory.identity.Role;
import com.dormitory.identity.UserStatus;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

public record CurrentUserSnapshot(@JsonSerialize(using = ToStringSerializer.class) Long id,
                                  Role role, UserStatus status) implements Serializable {}
