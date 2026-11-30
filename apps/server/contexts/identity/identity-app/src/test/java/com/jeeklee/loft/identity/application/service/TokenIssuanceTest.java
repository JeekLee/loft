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
    private final AvatarService avatars = mock(AvatarService.class);
    private final TokenIssuance service =
            new TokenIssuance(accounts, families, tokens, Clock.fixed(now, ZoneOffset.UTC), avatars, family -> {});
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
        when(families.verifies(eq(fid), anyLong(), anyString())).thenReturn(true);
        for (var current : List.of(
                Optional.<AuthAccount>empty(),
                Optional.of(new AuthAccount(id, "USER", 5, true)),
                Optional.of(new AuthAccount(id, "USER", 4, false)))) {
            when(accounts.find(id)).thenReturn(current);
            assertThatThrownBy(() -> service.refresh(refresh))
                    .isInstanceOfSatisfying(
                            AbstractException.class,
                            e -> assertThat(e.errorCode().getCode()).isEqualTo("IDN-901"));
        }
        verify(families, times(3)).revoke(fid);
        clearInvocations(families);
        when(families.verifies(eq(fid), anyLong(), anyString())).thenReturn(false);
        for (var current : List.of(
                Optional.<AuthAccount>empty(),
                Optional.of(new AuthAccount(id, "USER", 5, true)),
                Optional.of(new AuthAccount(id, "USER", 4, false)))) {
            when(accounts.find(id)).thenReturn(current);
            assertThatThrownBy(() -> service.refresh(refresh)).isInstanceOf(AbstractException.class);
        }
        verify(families, never()).revoke(anyString());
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

    @Test
    void completionCommitsBeforeIssueAndRecoversSameAvatar() {
        var avatar = new UserData.AvatarData("s", "h", "c", "o", "a");
        var saved = new UserData(id, "fixture@example.test", "USER", null, avatar, "COMPLETE");
        when(avatars.setAvatar(id, avatar)).thenReturn(saved);
        when(accounts.find(id)).thenReturn(Optional.of(new AuthAccount(id, "USER", 0, true)));
        when(tokens.access(any(), any())).thenReturn(new IssuedToken("fixture", now.plusSeconds(900)));
        doThrow(com.jeeklee.loft.shared.exception.ExceptionCreator.create(AuthErrorCode.AUTH_UNAVAILABLE))
                .doNothing()
                .when(families)
                .create(any());
        assertThatThrownBy(() -> service.completeAvatar(id, avatar, true)).isInstanceOf(AbstractException.class);
        assertThat(service.completeAvatar(id, avatar, true).tokensIfIssued()).isPresent();
        // A response can be lost too: the same committed look still permits another TEMP completion.
        assertThat(service.completeAvatar(id, avatar, true).tokensIfIssued()).isPresent();
        var order = inOrder(avatars, accounts, families);
        for (int n = 0; n < 3; n++) {
            order.verify(avatars).setAvatar(id, avatar);
            order.verify(accounts).find(id);
            order.verify(families).create(any());
        }
    }

    @Test
    void accessAvatarEditCreatesNoFamilyAndAmbientTransactionIsRejected() {
        var avatar = new UserData.AvatarData("s", "h", "c", "o", "a");
        when(avatars.setAvatar(id, avatar)).thenReturn(new UserData(id, "e", "USER", null, avatar, "COMPLETE"));
        assertThat(service.completeAvatar(id, avatar, false).tokensIfIssued()).isEmpty();
        verifyNoInteractions(families, accounts, tokens);
        org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> service.completeAvatar(id, avatar, true))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clear();
        }
        verify(avatars, times(1)).setAvatar(id, avatar);
    }

    @Test
    void logoutValidatesBearerAndPropagatesDependencyFailure() {
        String fid = UUID.randomUUID().toString();
        String bearer = fid + ".0." + "a".repeat(43);
        service.logout(bearer);
        service.logout(bearer);
        verify(families, times(2)).revokeBearer(fid, 0, TokenIssuance.digest(bearer));
        assertThatThrownBy(() -> service.logout(fid + ".0.invalid")).isInstanceOf(AbstractException.class);
        doThrow(com.jeeklee.loft.shared.exception.ExceptionCreator.create(AuthErrorCode.AUTH_UNAVAILABLE))
                .when(families)
                .revokeBearer(anyString(), anyLong(), anyString());
        assertThatThrownBy(() -> service.logout(bearer))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(AuthErrorCode.AUTH_UNAVAILABLE));
    }

    @Test
    void realAvatarServiceKeepsCommittedAppearanceAcrossIssuanceFailure() {
        var users = new com.jeeklee.loft.identity.application.support.InMemoryUserRepository();
        var user = com.jeeklee.loft.identity.application.support.IdentityTestUsers.user("completion")
                .changeNickname(new com.jeeklee.loft.identity.domain.model.user.Nickname(
                        com.jeeklee.loft.identity.domain.model.user.NicknameName.of("Luna"),
                        com.jeeklee.loft.identity.domain.model.user.NicknameTag.of(1234)));
        users.put(user);
        var events = new ArrayList<Object>();
        var avatars = new AvatarService(
                users, new com.jeeklee.loft.identity.application.support.FakeAvatarCatalog(), events::add);
        AuthAccounts stored = raw -> users.findById(new com.jeeklee.loft.identity.domain.model.user.UserId(raw))
                .map(u -> new AuthAccount(raw, u.role().name(), 0, u.onboarded()));
        var issuance =
                new TokenIssuance(stored, families, tokens, Clock.fixed(now, ZoneOffset.UTC), avatars, family -> {});
        when(tokens.access(any(), any())).thenAnswer(call -> {
            assertThat(users.findById(user.id()).orElseThrow().onboarded()).isTrue();
            return new IssuedToken("fixture", now.plusSeconds(900));
        });
        doThrow(com.jeeklee.loft.shared.exception.ExceptionCreator.create(AuthErrorCode.AUTH_UNAVAILABLE))
                .doNothing()
                .when(families)
                .create(any());
        var avatar = UserData.AvatarData.of(com.jeeklee.loft.identity.application.support.FakeAvatarCatalog.OTHER);
        assertThatThrownBy(() -> issuance.completeAvatar(user.id().value(), avatar, true))
                .isInstanceOf(AbstractException.class);
        int saves = users.saves();
        var recovered = issuance.completeAvatar(user.id().value(), avatar, true);
        assertThat(recovered.user().onboarded()).isTrue();
        assertThat(recovered.tokensIfIssued()).isPresent();
        assertThat(users.saves()).isEqualTo(saves);
        assertThat(events).hasSize(1);
    }

    @Test
    void temporaryIncompleteAvatarSaveReturnsViewerWithoutIssuance() {
        var avatar = new UserData.AvatarData("s", "h", "c", "o", "a");
        var saved = new UserData(id, "fixture@example.test", "USER", null, avatar, "NICKNAME");
        when(avatars.setAvatar(id, avatar)).thenReturn(saved);
        var result = service.completeAvatar(id, avatar, true);
        assertThat(result.user()).isEqualTo(saved);
        assertThat(result.tokensIfIssued()).isEmpty();
        verify(avatars).setAvatar(id, avatar);
        verifyNoInteractions(accounts, families, tokens);
    }
}
