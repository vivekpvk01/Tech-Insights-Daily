package com.commitguard.exception;

public class DuplicateRepositoryException extends RuntimeException {

    public DuplicateRepositoryException(String message) {
        super(message);
    }
}
