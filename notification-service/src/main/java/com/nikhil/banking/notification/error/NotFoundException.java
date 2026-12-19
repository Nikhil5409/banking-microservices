package com.nikhil.banking.notification.error;

/** Doesn't exist OR isn't the caller's; both look identical so nobody can probe what exists. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
