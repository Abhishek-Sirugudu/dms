package com.example.dms.team;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record TeamMemberUpdateRequest(
    @NotBlank String username,
    @NotBlank String fullName,
    @Size(min = 12, message = "Password must be at least 12 characters")
    String password,
    @NotEmpty Set<String> roles,
    boolean active
) {
}
