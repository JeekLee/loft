package com.jeeklee.loft.social.application.port;

/** Direct byte-frame enqueue; presentation supplies the unchanged wire encoding. */
public interface SocialPushDelivery {
    int toUser(String user, byte[] frame);
}
