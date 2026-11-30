package com.jeeklee.loft.identity.infrastructure.dao;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.infrastructure.repository.jpa.JpaUserRepository;
import com.jeeklee.loft.shared.exception.AbstractException;
import org.junit.jupiter.api.Test;

class JpaAuthAccountsTest {
    @Test
    void databaseOutageIs503WithoutPrivateDiagnostic() {
        var repository = mock(JpaUserRepository.class);
        when(repository.findById("user"))
                .thenThrow(
                        new org.springframework.dao.DataAccessResourceFailureException("private database diagnostic"));
        assertThatThrownBy(() -> new JpaAuthAccounts(repository).find("user"))
                .isInstanceOfSatisfying(AbstractException.class, failure -> {
                    assertThat(failure.errorCode().getCode()).isEqualTo("IDN-905");
                    assertThat(failure.getCause()).isNull();
                    assertThat(failure.toString()).doesNotContain("private database diagnostic");
                });
    }
}
