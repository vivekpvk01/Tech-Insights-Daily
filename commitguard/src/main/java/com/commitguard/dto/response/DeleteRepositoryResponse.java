package com.commitguard.dto.response;

public record DeleteRepositoryResponse(
        Long id,
        String status,
        String message
) {
}
