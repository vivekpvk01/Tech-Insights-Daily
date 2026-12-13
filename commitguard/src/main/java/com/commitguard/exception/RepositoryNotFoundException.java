package com.commitguard.exception;

public class RepositoryNotFoundException extends RuntimeException {

    public RepositoryNotFoundException(Long repositoryId) {
        super("Repository not found with id: " + repositoryId);
    }

    public RepositoryNotFoundException(String message) {
        super(message);
    }
}
