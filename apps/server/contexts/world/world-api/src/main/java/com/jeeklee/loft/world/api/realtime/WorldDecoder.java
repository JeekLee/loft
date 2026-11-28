package com.jeeklee.loft.world.api.realtime;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.world.application.dto.WorldInput;
import org.jspecify.annotations.Nullable;

final class WorldDecoder {
    private WorldDecoder() {}

    static WorldInput decode(ClientMessage message, String user, String connection) {
        return switch (message.getBodyCase()) {
            case MOVE -> {
                var c = message.getMove();
                yield new WorldInput.Move(
                        user,
                        connection,
                        new WorldInput.Point(c.getX(), c.getY()),
                        facing(c.getFacing()),
                        c.getMoving(),
                        Integer.toUnsignedLong(c.getInputSeq()));
            }
            case USE_ELEVATOR ->
                new WorldInput.UseElevator(
                        user, connection, message.getUseElevator().getFloorId());
            case SEND_CHAT ->
                new WorldInput.SendChat(user, connection, message.getSendChat().getText());
            case SEND_EMOTE ->
                new WorldInput.SendEmote(
                        user, connection, emote(message.getSendEmote().getKind()));
            case SIT -> new WorldInput.Sit(user, connection, message.getSit().getSeatId());
            case STAND -> new WorldInput.Stand(user, connection);
            case REQUEST_SNAPSHOT -> new WorldInput.RequestSnapshot(user, connection);
            case LIST_FLOORS -> new WorldInput.ListFloors(connection);
            case TALKBACK_HOLD ->
                new WorldInput.TalkbackHold(
                        user, connection, message.getTalkbackHold().getHolding());
            case SET_AWAY ->
                new WorldInput.SetAway(user, connection, message.getSetAway().getAway());
            case SET_TALKBACK_ENABLED ->
                new WorldInput.SetTalkbackEnabled(
                        user, connection, message.getSetTalkbackEnabled().getEnabled());
            case KICK_FROM_STUDIO ->
                new WorldInput.KickFromStudio(
                        user,
                        connection,
                        message.getKickFromStudio().getUserId(),
                        message.getKickFromStudio().getBanMinutes());
            case LEAVE_STUDIO -> new WorldInput.LeaveStudio(user, connection);
            default -> throw new IllegalArgumentException("Not a world command: " + message.getBodyCase());
        };
    }

    private static @Nullable String facing(com.jeeklee.loft.protocol.v1.Facing value) {
        return switch (value) {
            case FACING_DOWN -> "DOWN";
            case FACING_UP -> "UP";
            case FACING_LEFT -> "LEFT";
            case FACING_RIGHT -> "RIGHT";
            case FACING_UNSPECIFIED, UNRECOGNIZED -> null;
        };
    }

    private static String emote(com.jeeklee.loft.protocol.v1.EmoteKind value) {
        return switch (value) {
            case EMOTE_KIND_CLAP -> "CLAP";
            case EMOTE_KIND_MUSIC -> "MUSIC";
            case EMOTE_KIND_HEART -> "HEART";
            case EMOTE_KIND_THUMBS_UP -> "THUMBS_UP";
            case EMOTE_KIND_LAUGH -> "LAUGH";
            case EMOTE_KIND_WOW -> "WOW";
            default -> "INVALID";
        };
    }
}
