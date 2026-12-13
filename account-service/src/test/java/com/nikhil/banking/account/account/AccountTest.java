package com.nikhil.banking.account.account;

import com.nikhil.banking.account.error.AccountStateException;
import com.nikhil.banking.account.error.InsufficientFundsException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

    private Account newAccount() {
        return new Account("123456789012", 1L, "nikhil", AccountType.SAVINGS, "INR");
    }

    @Test
    void newAccountStartsActiveWithZeroBalance() {
        Account account = newAccount();

        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.getBalance()).isEqualByComparingTo("0");
    }

    @Test
    void creditThenDebitUpdatesBalance() {
        Account account = newAccount();
        account.credit(new BigDecimal("100.00"));
        account.debit(new BigDecimal("30.50"));

        assertThat(account.getBalance()).isEqualByComparingTo("69.50");
    }

    @Test
    void cannotDebitMoreThanBalance() {
        Account account = newAccount();
        account.credit(new BigDecimal("10.00"));

        assertThatThrownBy(() -> account.debit(new BigDecimal("10.01")))
                .isInstanceOf(InsufficientFundsException.class);
        assertThat(account.getBalance()).isEqualByComparingTo("10.00");
    }

    @Test
    void frozenAccountCannotMoveMoney() {
        Account account = newAccount();
        account.credit(new BigDecimal("10.00"));
        account.freeze();

        assertThatThrownBy(() -> account.debit(BigDecimal.ONE)).isInstanceOf(AccountStateException.class);
        assertThatThrownBy(() -> account.credit(BigDecimal.ONE)).isInstanceOf(AccountStateException.class);
    }

    @Test
    void freezeAndUnfreezeOnlyFromTheRightState() {
        Account account = newAccount();

        assertThatThrownBy(account::unfreeze).isInstanceOf(AccountStateException.class);
        account.freeze();
        assertThatThrownBy(account::freeze).isInstanceOf(AccountStateException.class);
        account.unfreeze();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void ownershipCheck() {
        Account account = newAccount();

        assertThat(account.isOwnedBy(1L)).isTrue();
        assertThat(account.isOwnedBy(2L)).isFalse();
    }
}
