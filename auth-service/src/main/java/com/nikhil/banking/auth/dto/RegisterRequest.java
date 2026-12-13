package com.nikhil.banking.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(

        @NotBlank
        @Size(min = 3, max = 30)
        @Pattern(regexp = "^[a-zA-Z0-9._-]+$",
                message = "may only contain letters, digits, dots, underscores and hyphens")
        String username,

        @NotBlank
        @Email
        @Size(max = 254)
        String email,

        // BCrypt only uses the first 72 bytes of a password, so cap it there.
        @NotBlank
        @Size(min = 8, max = 72)
        String password
) {
}
