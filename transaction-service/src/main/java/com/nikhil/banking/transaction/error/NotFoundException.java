package com.nikhil.banking.transaction.error;

/**
 * An account or transaction doesn't exist OR isn't the caller's.
 * Both cases look identical so nobody can probe what exists.
 */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
