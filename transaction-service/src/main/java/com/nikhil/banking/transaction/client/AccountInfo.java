package com.nikhil.banking.transaction.client;

public record AccountInfo(String accountNumber, Long ownerId, String status, String currency) {

    public boolean isOwnedBy(Long userId) {
        return ownerId != null && ownerId.equals(userId);
    }
}
