package com.nikhil.banking.notification.event;

/** The event can never be processed, however often it is retried. */
public class InvalidEventException extends RuntimeException {

    public InvalidEventException(String message) {
        super(message);
    }
}
