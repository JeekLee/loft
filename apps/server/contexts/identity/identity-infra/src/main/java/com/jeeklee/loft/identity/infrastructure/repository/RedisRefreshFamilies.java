package com.jeeklee.loft.identity.infrastructure.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.dto.RefreshFamily;
import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.identity.application.port.RefreshFamilies;
import com.jeeklee.loft.shared.exception.*;
import java.time.Instant;
import java.util.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/** One bounded JSON value per family. No bearer, user index, or unbounded tombstones; wired by IdentityAuthStorageConfig. */
public final class RedisRefreshFamilies implements RefreshFamilies {
    private static final String PREFIX = "loft:auth:v1:family:";
    private static final DefaultRedisScript<Long> CREATE = new DefaultRedisScript<>("""
        local t=redis.call('TIME')
        local now=t[1]*1000+math.floor(t[2]/1000)
        if tonumber(ARGV[2])<=now then return 0 end
        if redis.call('SET',KEYS[1],ARGV[1],'NX','PXAT',ARGV[2]) then return 1 end
        return 0
        """, Long.class);
    private static final DefaultRedisScript<Long> ROTATE = new DefaultRedisScript<>("""
        local raw=redis.call('GET',KEYS[1])
        if not raw then return 0 end
        local f=cjson.decode(raw)
        local t=redis.call('TIME')
        local now=t[1]*1000+math.floor(t[2]/1000)
        if now>=tonumber(f.absoluteExpiresAt) then redis.call('DEL',KEYS[1]); return 0 end
        local generation=tonumber(ARGV[1])
        local current=tonumber(f.generation)
        if generation<current then
          if generation~=current-1 or f.previousDigest~=ARGV[2] then return 4 end
          if now-tonumber(f.rotatedAt)<3000 then return 2 end
          redis.call('DEL',KEYS[1]); return 3
        end
        if generation~=current or f.digest~=ARGV[2] then return 4 end
        f.previousDigest=f.digest
        f.generation=string.format('%.0f',current+1)
        f.digest=ARGV[3]
        f.rotatedAt=string.format('%.0f',now)
        -- A single SET is the sole mutation: OOM cannot leave a partially rotated family.
        redis.call('SET',KEYS[1],cjson.encode(f),'XX','KEEPTTL')
        return 1
        """, Long.class);
    private static final DefaultRedisScript<Long> REVOKE_BEARER = new DefaultRedisScript<>("""
        local raw=redis.call('GET',KEYS[1])
        if not raw then return 1 end
        local f=cjson.decode(raw)
        local generation=tonumber(ARGV[1])
        local current=tonumber(f.generation)
        if generation==current and f.digest==ARGV[2] then
          redis.call('DEL',KEYS[1]); return 1
        end
        if generation==current-1 and f.previousDigest==ARGV[2] then
          local t=redis.call('TIME')
          local now=t[1]*1000+math.floor(t[2]/1000)
          if now-tonumber(f.rotatedAt)<3000 then return 3 end
          redis.call('DEL',KEYS[1]); return 2
        end
        return 0
        """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RedisRefreshFamilies(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void create(RefreshFamily family) {
        try {
            Map<String, String> value = Map.of(
                    "id",
                    family.id(),
                    "userId",
                    family.userId(),
                    "authVersion",
                    Long.toString(family.authVersion()),
                    "createdAt",
                    Long.toString(family.createdAt().toEpochMilli()),
                    "absoluteExpiresAt",
                    Long.toString(family.absoluteExpiresAt().toEpochMilli()),
                    "generation",
                    Long.toString(family.generation()),
                    "digest",
                    family.digest());
            Long result = redisTemplate.execute(
                    CREATE,
                    List.of(key(family.id())),
                    objectMapper.writeValueAsString(value),
                    Long.toString(family.absoluteExpiresAt().toEpochMilli()));
            if (!Long.valueOf(1).equals(result)) throw ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID);
        } catch (AbstractException e) {
            throw e;
        } catch (Exception e) {
            throw unavailable();
        }
    }

    @Override
    public Optional<RefreshFamily> find(String familyId) {
        try {
            String value = redisTemplate.opsForValue().get(key(familyId));
            if (value == null) return Optional.empty();
            Map<String, String> f = objectMapper.readValue(value, new TypeReference<Map<String, String>>() {});
            return Optional.of(new RefreshFamily(
                    required(f, "id"),
                    required(f, "userId"),
                    Long.parseLong(required(f, "authVersion")),
                    Instant.ofEpochMilli(Long.parseLong(required(f, "createdAt"))),
                    Instant.ofEpochMilli(Long.parseLong(required(f, "absoluteExpiresAt"))),
                    Long.parseLong(required(f, "generation")),
                    required(f, "digest")));
        } catch (Exception e) {
            throw unavailable();
        }
    }

    @Override
    public boolean verifies(String familyId, long generation, String digest) {
        var script = new DefaultRedisScript<Long>("""
            local raw=redis.call('GET',KEYS[1])
            if not raw then return 0 end
            local f=cjson.decode(raw)
            local g=tonumber(ARGV[1])
            local current=tonumber(f.generation)
            if (g==current and f.digest==ARGV[2]) or
               (g==current-1 and f.previousDigest==ARGV[2]) then return 1 end
            return 0
            """, Long.class);
        try {
            Long result = redisTemplate.execute(script, List.of(key(familyId)), Long.toString(generation), digest);
            if (result == null) throw unavailable();
            return result == 1L;
        } catch (Exception ignored) {
            throw unavailable();
        }
    }

    @Override
    public void rotate(String familyId, long generation, String digest, String successorDigest) {
        Long result;
        try {
            result = redisTemplate.execute(
                    ROTATE, List.of(key(familyId)), Long.toString(generation), digest, successorDigest);
        } catch (Exception e) {
            throw unavailable();
        }
        if (result == null) throw unavailable();
        switch (result.intValue()) {
            case 1 -> {
                return;
            }
            case 2 -> throw ExceptionCreator.create(AuthErrorCode.REFRESH_RACE);
            case 3 -> throw ExceptionCreator.create(AuthErrorCode.REFRESH_REUSED);
            case 0 -> throw ExceptionCreator.create(AuthErrorCode.REFRESH_EXPIRED);
            default -> throw ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID);
        }
    }

    @Override
    public void revokeBearer(String familyId, long generation, String digest) {
        Long result;
        try {
            result = redisTemplate.execute(REVOKE_BEARER, List.of(key(familyId)), Long.toString(generation), digest);
        } catch (Exception e) {
            throw unavailable();
        }
        if (result == null) throw unavailable();
        if (result == 3L) throw ExceptionCreator.create(AuthErrorCode.REFRESH_RACE);
        if (result == 2L) throw ExceptionCreator.create(AuthErrorCode.REFRESH_REUSED);
        if (result != 1L) throw ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID);
    }

    @Override
    public void revoke(String familyId) {
        try {
            redisTemplate.delete(key(familyId));
        } catch (Exception e) {
            throw unavailable();
        }
    }

    private static String key(String id) {
        return PREFIX + id;
    }

    private static String required(Map<String, String> f, String key) {
        return Objects.requireNonNull(f.get(key));
    }

    private static AbstractException unavailable() {
        return ExceptionCreator.create(AuthErrorCode.AUTH_UNAVAILABLE);
    }
}
