package com.jeeklee.loft.gathering.application.port;

import java.util.*;

public interface GatheringInvitationSender {
    int send(UUID owner, String gatheringId, String title, Collection<UUID> recipients);
}
