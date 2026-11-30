package com.jeeklee.loft.studio.application.port;
/** Enqueue to all authenticated tabs, including tabs without world membership. */
public interface StudioPushDelivery {
    void toAll(byte[] frame);
}
