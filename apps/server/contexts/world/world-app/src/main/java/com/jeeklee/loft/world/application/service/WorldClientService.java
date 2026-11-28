package com.jeeklee.loft.world.application.service;

import com.jeeklee.loft.world.application.dto.WorldInput;
import com.jeeklee.loft.world.application.port.WorldClientDelivery;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.presence.ChatText;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class WorldClientService {
    private final WorldFacade worldFacade;
    private final WorldClientDelivery worldClientDelivery;

    public void limited(String connection) {
        worldClientDelivery.error(connection, WorldErrorCode.RATE_LIMITED);
    }

    public void notJoined(String connection) {
        worldClientDelivery.rejected(connection, WorldErrorCode.NOT_JOINED);
    }

    public void submit(String connection, WorldInput input) {
        WorldErrorCode error = switch (input) {
            case WorldInput.UseElevator c when c.floor().isBlank() -> WorldErrorCode.UNKNOWN_FLOOR;
            case WorldInput.SendChat c when ChatText.parse(c.text()).isEmpty() -> WorldErrorCode.INVALID_CHAT;
            case WorldInput.SendEmote c when c.kind().equals("INVALID") -> WorldErrorCode.INVALID_EMOTE;
            case WorldInput.Sit c when c.seatId().isBlank() -> WorldErrorCode.UNKNOWN_SEAT;
            default -> null;
        };
        if (error != null) worldClientDelivery.error(connection, error);
        else if (!worldFacade.offer(input))
            worldClientDelivery.close(connection, WorldClientDelivery.Closure.OVERLOADED);
    }
}
