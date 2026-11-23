package com.jeeklee.loft.studio.application.port;

import java.util.*;

public interface StudioEventInvitationSender {
    int send(UUID owner, String gatheringId, String title, Collection<UUID> recipients);
}
