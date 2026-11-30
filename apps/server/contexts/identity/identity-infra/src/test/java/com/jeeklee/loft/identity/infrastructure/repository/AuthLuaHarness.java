package com.jeeklee.loft.identity.infrastructure.repository;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.luaj.vm2.*;
import org.luaj.vm2.lib.*;
import org.luaj.vm2.lib.jse.JsePlatform;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

/** Runs the actual adapter Lua with in-memory Redis command primitives, no Redis process/container.
 * This checks script decisions, not Redis atomicity, eviction, networking or server TTL behavior.
 */
final class AuthLuaHarness {
    final ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json().build();
    final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    final Map<String, String> values = new HashMap<>();
    final Map<String, Long> deadlines = new HashMap<>();
    long now = 1_000_000;

    @SuppressWarnings("unchecked")
    AuthLuaHarness() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenAnswer(call -> {
                    RedisScript<?> script = call.getArgument(0);
                    List<String> keys = call.getArgument(1);
                    Object[] args = call.getArguments();
                    Globals globals = JsePlatform.standardGlobals();
                    LuaTable keyTable = new LuaTable();
                    for (int i = 0; i < keys.size(); i++) keyTable.set(i + 1, keys.get(i));
                    LuaTable argTable = new LuaTable();
                    for (int i = 2; i < args.length; i++) argTable.set(i - 1, args[i].toString());
                    globals.set("KEYS", keyTable);
                    globals.set("ARGV", argTable);
                    LuaTable redisTable = new LuaTable();
                    redisTable.set("call", new VarArgFunction() {
                        @Override
                        public Varargs invoke(Varargs arguments) {
                            return command(arguments);
                        }
                    });
                    globals.set("redis", redisTable);
                    LuaTable json = new LuaTable();
                    json.set("decode", new OneArgFunction() {
                        @Override
                        public LuaValue call(LuaValue raw) {
                            try {
                                LuaTable table = new LuaTable();
                                objectMapper
                                        .readTree(raw.checkjstring())
                                        .fields()
                                        .forEachRemaining(entry -> table.set(
                                                entry.getKey(), entry.getValue().asText()));
                                return table;
                            } catch (Exception e) {
                                throw new AssertionError(e);
                            }
                        }
                    });
                    json.set("encode", new OneArgFunction() {
                        @Override
                        public LuaValue call(LuaValue raw) {
                            try {
                                Map<String, String> fields = new LinkedHashMap<>();
                                LuaValue key = LuaValue.NIL;
                                while (true) {
                                    Varargs next = raw.checktable().next(key);
                                    key = next.arg1();
                                    if (key.isnil()) break;
                                    fields.put(key.checkjstring(), next.arg(2).tojstring());
                                }
                                return LuaValue.valueOf(objectMapper.writeValueAsString(fields));
                            } catch (Exception failure) {
                                throw new AssertionError(failure);
                            }
                        }
                    });
                    globals.set("cjson", json);
                    LuaValue result = globals.load(script.getScriptAsString(), "production-auth-script")
                            .call();
                    return result.isnil()
                            ? null
                            : script.getResultType() == Long.class ? result.tolong() : result.checkjstring();
                });
    }

    private LuaValue command(Varargs args) {
        String command = args.arg(1).checkjstring();
        if (command.equals("TIME")) {
            LuaTable time = new LuaTable();
            time.set(1, Long.toString(now / 1000));
            time.set(2, Long.toString((now % 1000) * 1000));
            return time;
        }
        String key = args.arg(2).checkjstring();
        if (deadlines.getOrDefault(key, Long.MAX_VALUE) <= now) {
            values.remove(key);
            deadlines.remove(key);
        }
        return switch (command) {
            case "GET" -> values.containsKey(key) ? LuaValue.valueOf(values.get(key)) : LuaValue.NIL;
            case "DEL" -> {
                boolean removed = values.remove(key) != null;
                deadlines.remove(key);
                yield LuaValue.valueOf(removed ? 1 : 0);
            }
            case "SET" -> {
                if (args.arg(4).checkjstring().equals("XX")
                        && args.arg(5).checkjstring().equals("KEEPTTL")) {
                    if (!values.containsKey(key)) yield LuaValue.NIL;
                    values.put(key, args.arg(3).checkjstring());
                    yield LuaValue.valueOf("OK");
                }
                if (!args.arg(4).checkjstring().equals("NX")
                        || !args.arg(5).checkjstring().equals("PXAT"))
                    throw new AssertionError("Unsupported SET options");
                if (values.containsKey(key)) yield LuaValue.NIL;
                values.put(key, args.arg(3).checkjstring());
                deadlines.put(key, Long.parseLong(args.arg(6).checkjstring()));
                yield LuaValue.valueOf("OK");
            }
            default -> throw new AssertionError("Unsupported Redis primitive");
        };
    }
}
