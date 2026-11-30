package com.jeeklee.loft.identity.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.dto.*;
import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.identity.application.port.*;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class TokenIssuanceTest {
    private final AuthAccounts accounts = mock(AuthAccounts.class);
    private final RefreshFamilies families = mock(RefreshFamilies.class);
    private final AccessTokens tokens = mock(AccessTokens.class);
    private final Instant now = Instant.parse("2026-11-30T00:00:00Z");
    private final TokenIssuance service =
            new TokenIssuance(accounts, families, tokens, Clock.fixed(now, ZoneOffset.UTC));
    private final String id = UUID.randomUUID().toString();

    @Test
    void familyExpiryIsAbsoluteAndOnlyDigestIsStored() {
        when(accounts.find(id)).thenReturn(Optional.of(new AuthAccount(id, "USER", 4, true)));
        when(tokens.access(any(), any())).thenReturn(new IssuedToken("redacted-fixture", now.plusSeconds(900)));
        var issued = service.issue(id);
        var family = ArgumentCaptor.forClass(RefreshFamily.class);
        verify(families).create(family.capture());
        assertThat(family.getValue().absoluteExpiresAt()).isEqualTo(now.plus(Duration.ofDays(30)));
        assertThat(family.getValue().digest())
                .isEqualTo(TokenIssuance.digest(issued.refresh().value()));
        assertThat(family.getValue().toString()).doesNotContain(issued.refresh().value());
        assertThat(issued.refresh().value().split("\\.")[2]).hasSize(43);
    }

    @Test
    void refreshUsesCurrentRoleAndKeepsFamilyExpiry() {
        String fid = UUID.randomUUID().toString();
        String refresh = fid + ".0." + "a".repeat(43);
        var family = new RefreshFamily(
                fid, id, 4, now.minusSeconds(60), now.plusSeconds(3600), 0, TokenIssuance.digest(refresh));
        when(families.find(fid)).thenReturn(Optional.of(family));
        var current = new AuthAccount(id, "USER", 4, true);
        when(accounts.find(id)).thenReturn(Optional.of(current));
        when(tokens.access(current, fid)).thenReturn(new IssuedToken("redacted-fixture", now.plusSeconds(900)));
        var issued = service.refresh(refresh);
        verify(tokens).access(current, fid);
        verify(families)
                .rotate(
                        eq(fid),
                        eq(0L),
                        eq(TokenIssuance.digest(refresh)),
                        eq(TokenIssuance.digest(issued.refresh().value())));
        assertThat(issued.refresh().expiresAt()).isEqualTo(family.absoluteExpiresAt());
    }

    @Test
    void deletionAndVersionMismatchRevokeBeforeIssuance() {
        String fid = UUID.randomUUID().toString();
        String refresh = fid + ".0." + "a".repeat(43);
        when(families.find(fid))
                .thenReturn(Optional.of(new RefreshFamily(fid, id, 4, now, now.plusSeconds(300), 0, "digest")));
        for (var current : List.of(Optional.<AuthAccount>empty(), Optional.of(new AuthAccount(id, "USER", 5, true)))) {
            when(accounts.find(id)).thenReturn(current);
            assertThatThrownBy(() -> service.refresh(refresh))
                    .isInstanceOfSatisfying(
                            AbstractException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(AuthErrorCode.REFRESH_INVALID));
        }
        verify(families, times(2)).revoke(fid);
        verifyNoInteractions(tokens);
    }

    @Test
    void incompleteOnboardingOnlyReceivesTemp() {
        var account = new AuthAccount(id, "USER", 0, false);
        when(accounts.find(id)).thenReturn(Optional.of(account));
        when(tokens.temporary(account)).thenReturn(new IssuedToken("redacted-fixture", now.plusSeconds(900)));
        service.temporary(id);
        assertThatThrownBy(() -> service.issue(id)).isInstanceOf(AbstractException.class);
        verify(tokens).temporary(account);
        verifyNoInteractions(families);
    }
}
