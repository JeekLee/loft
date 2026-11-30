package com.jeeklee.loft.identity.infrastructure.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.dto.OAuthContext;
import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.identity.application.port.OAuthContexts;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/** Dormant, JSON-only bounded OAuth storage. No raw state or browser binding is stored. */
public final class RedisOAuthContexts implements OAuthContexts {
    private static final String PREFIX = "loft:auth:v1:oauth:";
    private static final DefaultRedisScript<Long> CREATE = new DefaultRedisScript<>("""
        local t=redis.call('TIME')
        local now=t[1]*1000+math.floor(t[2]/1000)
        local expiry=tonumber(ARGV[2])
        if expiry<=now or expiry-now>630000 then return 0 end
        if redis.call('SET',KEYS[1],ARGV[1],'NX','PXAT',ARGV[2]) then return 1 end
        return 0
        """, Long.class);
    private static final DefaultRedisScript<String> CONSUME = new DefaultRedisScript<>("""
        local raw=redis.call('GET',KEYS[1])
        if not raw then return nil end
        local c=cjson.decode(raw)
        if c.bindingDigest~=ARGV[1] then return 'binding' end
        redis.call('DEL',KEYS[1])
        return raw
        """, String.class);
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    /** Supply the Spring-managed ObjectMapper (including Java time support) at cutover. */
    public RedisOAuthContexts(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public void create(OAuthContext context) {
        try {
            String raw = objectMapper.writeValueAsString(context);
            if (!Long.valueOf(1)
                    .equals(redis.execute(
                            CREATE,
                            List.of(key(context.stateDigest())),
                            raw,
                            Long.toString(context.expiresAt().toEpochMilli())))) throw new IllegalStateException();
        } catch (Exception e) {
            throw ExceptionCreator.create(AuthErrorCode.AUTH_UNAVAILABLE);
        }
    }

    @Override
    public Optional<OAuthContext> consume(String stateDigest, String bindingDigest) {
        return consumeObserved(stateDigest, bindingDigest, ignored -> {});
    }

    @Override
    public Optional<OAuthContext> consumeObserved(
            String stateDigest,
            String bindingDigest,
            java.util.function.Consumer<com.jeeklee.loft.identity.application.enums.OAuthContextResult> outcome) {
        if (!valid(stateDigest) || !valid(bindingDigest)) {
            outcome.accept(
                    !valid(stateDigest)
                            ? com.jeeklee.loft.identity.application.enums.OAuthContextResult.STATE
                            : com.jeeklee.loft.identity.application.enums.OAuthContextResult.BINDING);
            return Optional.empty();
        }
        try {
            String raw = redis.execute(CONSUME, List.of(key(stateDigest)), bindingDigest);
            outcome.accept(
                    raw == null
                            ? com.jeeklee.loft.identity.application.enums.OAuthContextResult.MISSING
                            : raw.equals("binding")
                                    ? com.jeeklee.loft.identity.application.enums.OAuthContextResult.BINDING
                                    : com.jeeklee.loft.identity.application.enums.OAuthContextResult.OK);
            if ("binding".equals(raw)) return Optional.empty();
            return raw == null ? Optional.empty() : Optional.of(objectMapper.readValue(raw, OAuthContext.class));
        } catch (Exception e) {
            throw ExceptionCreator.create(AuthErrorCode.AUTH_UNAVAILABLE);
        }
    }

    private static boolean valid(String digest) {
        return digest.length() == 64 && digest.matches("[0-9a-f]{64}");
    }

    private static String key(String digest) {
        if (!valid(digest)) throw new IllegalArgumentException("Invalid OAuth digest");
        return PREFIX + digest;
    }
}
