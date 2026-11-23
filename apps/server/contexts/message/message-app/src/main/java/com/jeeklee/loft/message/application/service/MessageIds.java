package com.jeeklee.loft.message.application.service;

import com.jeeklee.loft.message.domain.model.conversation.ConversationId;
import com.jeeklee.loft.message.domain.model.message.MessageId;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/**
 * Monotonic UUIDv7 ids (RFC 9562 method 1: a 12-bit counter in {@code rand_a} within one millisecond). In this single
 * instance, a later id always sorts after an earlier one, so (created_at, id) and id order agree with send order.
 */
@Component
public class MessageIds {
    private final Clock clock;
    private long lastMillis = -1;
    private int counter;

    public MessageIds(Clock clock) {
        this.clock = clock;
    }

    public record Stamp(String id, Instant at) {}

    /** The next id and its millisecond (stored as {@code created_at}, so the two orders agree). */
    public synchronized Stamp next() {
        long millis = clock.millis();
        if (millis <= lastMillis) {
            millis = lastMillis;
            counter++;
            if (counter > 0xfff) { // 4096 in one millisecond: borrow the next one
                millis++;
                counter = 0;
            }
        } else {
            counter = 0;
        }
        lastMillis = millis;
        long msb = (millis << 16) | 0x7000L | counter;
        long lsb = (ThreadLocalRandom.current().nextLong() & 0x3fffffffffffffffL) | 0x8000000000000000L;
        return new Stamp(new UUID(msb, lsb).toString(), Instant.ofEpochMilli(millis));
    }

    public MessageId message(Stamp stamp) {
        return new MessageId(stamp.id());
    }

    public ConversationId conversation() {
        return new ConversationId(next().id());
    }
}
