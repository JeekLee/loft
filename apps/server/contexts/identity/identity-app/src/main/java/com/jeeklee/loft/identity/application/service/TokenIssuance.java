package com.jeeklee.loft.identity.application.service;

import com.jeeklee.loft.identity.application.dto.*;
import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.identity.application.port.*;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

/** Identity issuance and refresh orchestration; account policy is checked at refresh. */
@lombok.RequiredArgsConstructor
@org.springframework.stereotype.Service
public class TokenIssuance {
    private final AuthAccounts authAccounts;
    private final RefreshFamilies refreshFamilies;
    private final AccessTokens accessTokens;
    private final Clock clock;
    private final AvatarService avatarService;
    private final AuthAdmission authAdmission;
    private final SecureRandom random = new SecureRandom();

    public IssuedToken temporary(String userId) {
        AuthAccount account = account(userId);
        if (account.onboarded()) throw ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID);
        return accessTokens.temporary(account);
    }

    public AuthTokens issue(String userId) {
        AuthAccount account = account(userId);
        if (!account.onboarded()) throw ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID);
        Instant now = clock.instant();
        String fid = UUID.randomUUID().toString();
        String refresh = refresh(fid, 0);
        Instant expires = now.plus(Duration.ofDays(30));
        IssuedToken access = accessTokens.access(account, fid);
        refreshFamilies.create(new RefreshFamily(fid, userId, account.authVersion(), now, expires, 0, digest(refresh)));
        return new AuthTokens(access, new IssuedToken(refresh, expires));
    }

    public AuthTokens refresh(String token) {
        if (token.length() > 96) throw ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID);
        String[] parts = token.split("\\.", -1);
        long generation;
        try {
            if (parts.length != 3
                    || !UUID.fromString(parts[0]).toString().equals(parts[0])
                    || !parts[1].matches("0|[1-9][0-9]{0,14}")
                    || !parts[2].matches("[A-Za-z0-9_-]{43}")) throw new IllegalArgumentException();
            generation = Long.parseLong(parts[1]);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID);
        }
        RefreshFamily family = refreshFamilies
                .find(parts[0])
                .orElseThrow(() -> ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID));
        if (!clock.instant().isBefore(family.absoluteExpiresAt()))
            throw ExceptionCreator.create(AuthErrorCode.REFRESH_EXPIRED);
        boolean verified = refreshFamilies.verifies(family.id(), generation, digest(token));
        if (verified) authAdmission.requireFamily(family.id());
        AuthAccount account = authAccounts.find(family.userId()).orElse(null);
        if (account == null || account.authVersion() != family.authVersion() || !account.onboarded()) {
            if (verified) refreshFamilies.revoke(family.id());
            throw ExceptionCreator.create(
                    account != null && account.authVersion() != family.authVersion()
                            ? AuthErrorCode.REFRESH_VERSION_MISMATCH
                            : AuthErrorCode.REFRESH_INVALID);
        }
        // Prepare the JWT before mutating Redis; expose neither token unless atomic rotation succeeds.
        IssuedToken access = accessTokens.access(account, family.id());
        String successor = refresh(family.id(), generation + 1);
        refreshFamilies.rotate(family.id(), generation, digest(token), digest(successor));
        return new AuthTokens(access, new IssuedToken(successor, family.absoluteExpiresAt()));
    }

    /**
     * Save returns only after its repository transaction commits. Never join an outer transaction.
     * The future API caller derives temporaryCaller exclusively from the verified token kind.
     */
    public AvatarCompletion completeAvatar(String userId, UserData.AvatarData avatar, boolean temporaryCaller) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Issuance completion requires a committed avatar save");
        UserData saved = avatarService.setAvatar(userId, avatar);
        // Includes TEMP+COMPLETE same-avatar recovery after issuance failure or response loss.
        return new AvatarCompletion(saved, temporaryCaller && saved.onboarded() ? issue(userId) : null);
    }

    /** Current bearer only; missing/already removed families are idempotent. No account-wide logout. */
    public String logout(String token) {
        if (token.length() > 96) throw ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID);
        String[] parts = token.split("\\.", -1);
        try {
            if (parts.length != 3
                    || !UUID.fromString(parts[0]).toString().equals(parts[0])
                    || !parts[1].matches("0|[1-9][0-9]{0,14}")
                    || !parts[2].matches("[A-Za-z0-9_-]{43}")) throw new IllegalArgumentException();
            refreshFamilies.revokeBearer(parts[0], Long.parseLong(parts[1]), digest(token));
            return parts[0];
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID);
        }
    }

    private AuthAccount account(String userId) {
        return authAccounts.find(userId).orElseThrow(() -> ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID));
    }

    private String refresh(String fid, long generation) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return fid + "." + generation + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String digest(String token) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }
}
