package com.nikhil.banking.account.account;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/** Random 12-digit account numbers; SecureRandom so they can't be predicted. */
@Component
public class AccountNumberGenerator {

    private final SecureRandom random = new SecureRandom();

    public String next() {
        StringBuilder number = new StringBuilder(12);
        number.append(1 + random.nextInt(9)); // no leading zero
        for (int i = 1; i < 12; i++) {
            number.append(random.nextInt(10));
        }
        return number.toString();
    }
}
