package com.commitguard.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRepositoryRequest(
        @Size(max = 255, message = "Repository name must not exceed 255 characters")
        String name,

        @NotBlank(message = "localPath is required")
        String localPath
) {
}
