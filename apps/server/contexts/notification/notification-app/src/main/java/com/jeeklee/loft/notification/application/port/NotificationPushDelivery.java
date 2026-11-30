package com.jeeklee.loft.notification.application.port;

/** Direct delivery to all authenticated tabs of the recipient. */
public interface NotificationPushDelivery {
    int toUser(String user, byte[] frame);
}
