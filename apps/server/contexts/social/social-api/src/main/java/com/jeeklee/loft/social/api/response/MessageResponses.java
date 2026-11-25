package com.jeeklee.loft.social.api.response;

import com.jeeklee.loft.social.application.dto.ConversationSummary;
import com.jeeklee.loft.social.application.dto.Counterpart;
import com.jeeklee.loft.social.application.dto.MessageItem;
import com.jeeklee.loft.social.application.dto.Recipient;
import com.jeeklee.loft.social.application.service.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;

/** REST shapes of ruling R10 (ids are strings in JSON). */
public final class MessageResponses {
    private MessageResponses() {}

    @Schema(name = "Counterpart", description = "The other person; deleted accounts have no name")
    public record CounterpartView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            UUID userId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String displayName,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String tag,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean friend,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean deleted) {
        static CounterpartView of(Counterpart c) {
            return new CounterpartView(c.userId(), c.displayName(), c.tag(), c.friend(), c.deleted());
        }
    }

    @Schema(
            name = "RecipientCounterpart",
            description =
                    "A person before (or besides) a conversation, with whether I can send to them right now (R33)")
    public record RecipientView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            UUID userId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String displayName,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String tag,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean friend,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean deleted,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Whether I can send to them right now")
            boolean canSend,

            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    nullable = true,
                    description = "The MSG- code that would refuse my next send; null when canSend")
            @Nullable
            String refusal) {
        static RecipientView of(Recipient r) {
            var c = r.counterpart();
            return new RecipientView(
                    c.userId(), c.displayName(), c.tag(), c.friend(), c.deleted(), r.canSend(), r.refusal());
        }
    }

    @Schema(name = "ConversationLastMessage")
    public record LastMessageView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String id,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean senderIsMe,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "One line, at most 80 code points")
            String preview,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Instant createdAt,

            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"TEXT", "GATHERING_INVITE"})
            String kind) {}

    @Schema(name = "ConversationSummary")
    public record Summary(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String id,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            CounterpartView counterpart,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            LastMessageView lastMessage,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int unreadCount,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Whether I can send to them right now")
            boolean canSend,

            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    nullable = true,
                    description = "The MSG- code that would refuse my next send; null when canSend")
            @Nullable
            String refusal) {
        static Summary of(ConversationSummary s) {
            var last = s.lastMessage();
            return new Summary(
                    s.id(),
                    CounterpartView.of(s.counterpart()),
                    last == null
                            ? null
                            : new LastMessageView(
                                    last.id(), last.senderIsMe(), last.preview(), last.createdAt(), last.kind()),
                    s.unreadCount(),
                    s.canSend(),
                    s.refusal());
        }
    }

    @Schema(name = "MessageItem")
    public record Item(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String id,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String conversationId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            UUID senderId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Plain text; render as text only")
            String body,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Instant createdAt,

            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"TEXT", "GATHERING_INVITE"})
            String kind,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String gatheringId) {
        static Item of(MessageItem m) {
            return new Item(
                    m.id(), m.conversationId(), m.senderId(), m.body(), m.createdAt(), m.kind(), m.gatheringId());
        }
    }

    @Schema(name = "ConversationPage")
    public record Page(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<Summary> items,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            long unreadConversations,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, description = "Opaque cursor")
            @Nullable
            String nextBefore) {
        public static Page of(MessageQueries.ConversationPage p) {
            return new Page(p.items().stream().map(Summary::of).toList(), p.unreadConversations(), p.nextBefore());
        }
    }

    @Schema(name = "ConversationThread")
    public record ThreadView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Summary conversation,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Newest first")
            List<Item> items,

            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    nullable = true,
                    description = "The counterpart read up to this message (읽음)")
            @Nullable
            String counterpartReadUpTo,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String nextBefore) {
        public static ThreadView of(MessageQueries.ThreadPage t) {
            return new ThreadView(
                    Summary.of(t.conversation()),
                    t.items().stream().map(Item::of).toList(),
                    t.counterpartReadUpTo(),
                    t.nextBefore());
        }
    }

    @Schema(name = "ConversationWithUser")
    public record WithUser(
            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    nullable = true,
                    description = "Null until the first message creates it")
            @Nullable
            Summary conversation,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            RecipientView counterpart) {
        public static WithUser of(MessageQueries.WithUser w) {
            var c = w.conversation();
            return new WithUser(c == null ? null : Summary.of(c), RecipientView.of(w.counterpart()));
        }
    }

    @Schema(name = "SentMessage")
    public record Sent(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Item message,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Summary conversation) {
        public static Sent of(MessageService.Sent s) {
            return new Sent(Item.of(s.message()), Summary.of(s.conversation()));
        }
    }

    @Schema(name = "ConversationReadResult")
    public record ReadResult(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            long unreadConversations,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Summary conversation) {
        public static ReadResult of(MessageService.ReadResult r) {
            return new ReadResult(r.unreadConversations(), Summary.of(r.conversation()));
        }
    }

    @Schema(name = "MessageRecipient")
    public record RecipientResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            RecipientView counterpart) {
        public static RecipientResponse of(Recipient r) {
            return new RecipientResponse(RecipientView.of(r));
        }
    }
}
