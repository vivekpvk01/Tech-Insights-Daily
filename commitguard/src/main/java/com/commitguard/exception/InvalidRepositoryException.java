package com.commitguard.exception;

public class InvalidRepositoryException extends RuntimeException {

    public InvalidRepositoryException(String message) {
        super(message);
    }

    public InvalidRepositoryException(String message, Throwable cause) {
        super(message, cause);
    }
}
