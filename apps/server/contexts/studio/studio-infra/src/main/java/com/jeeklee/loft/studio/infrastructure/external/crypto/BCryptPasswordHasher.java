package com.jeeklee.loft.studio.infrastructure.external.crypto;

import com.jeeklee.loft.studio.application.port.PasswordHasher;
import com.jeeklee.loft.studio.domain.model.studio.StudioPassword;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * BCrypt (cost 10) over a SHA-256 digest of the password. BCrypt reads at most 72 bytes and Spring Security refuses
 * longer input, but a 32-character password can be up to 128 UTF-8 bytes (emoji): hashing first to a 44-character
 * Base64 digest keeps every allowed password distinct and within the limit.
 */
@Component
@RequiredArgsConstructor
class BCryptPasswordHasher implements PasswordHasher {

    private final BCryptPasswordEncoder BCryptPasswordEncoder = new BCryptPasswordEncoder();

    @Override
    public String hash(StudioPassword password) {
        return BCryptPasswordEncoder.encode(digest(password));
    }

    @Override
    public boolean matches(StudioPassword password, String hash) {
        return BCryptPasswordEncoder.matches(digest(password), hash);
    }

    private static String digest(StudioPassword password) {
        try {
            byte[] sha = MessageDigest.getInstance("SHA-256")
                    .digest(password.reveal().getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(sha);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every JDK", e);
        }
    }
}
