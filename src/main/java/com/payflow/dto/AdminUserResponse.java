package com.payflow.dto;

import com.payflow.entity.User;

import java.time.Instant;

public record AdminUserResponse(
        Long id,
        String fullName,
        String email,
        String role,
        Instant createdAt
) {
    public static AdminUserResponse from(User user) {
        return new AdminUserResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getRole().name(),
                user.getCreatedAt()
        );
    }
}
