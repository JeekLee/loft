package com.jeeklee.loft.shared.support.realtime;
/** Enqueue a direct frame for every registered tab, including tabs without world membership. */
public interface RealtimeOutbound {
    void toAll(byte[] frame);

    int toUser(String user, byte[] frame);
}
