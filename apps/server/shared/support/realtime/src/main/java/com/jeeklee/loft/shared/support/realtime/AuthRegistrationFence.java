package com.jeeklee.loft.shared.support.realtime;

import java.util.HashSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Dormant transport generation fence. Capture at handshake BEGIN, register under this
 * boundary, release on failure/close. Events invalidate existing and pending tickets;
 * later handshakes remain claims-only. Callbacks only mutate registry/enqueue I/O.
 * Capture before verification, without trusting parsed claims. Pending tickets remember
 * bounded intervening event subjects and compare them with verified claims at registration.
 * Tickets are bounded and hold no JWT; no persistent per-user tombstones are needed.
 */
public final class AuthRegistrationFence {
    private final int capacity;
    private static final int MAX_PENDING_EVENTS = 64;
    private final Set<Ticket> tickets = new HashSet<>();

    private record Subject(boolean user, String key) {}

    public AuthRegistrationFence(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity");
        this.capacity = capacity;
    }

    public static final class Ticket {
        private @Nullable String user;
        private @Nullable String family;
        private boolean invalidated;
        private final Set<Subject> pendingEvents = new HashSet<>();
        private Runnable enqueueClose = () -> {};

        private Ticket() {}
    }

    public synchronized Ticket begin() {
        if (tickets.size() >= capacity) throw new IllegalStateException("handshake capacity");
        Ticket ticket = new Ticket();
        tickets.add(ticket);
        return ticket;
    }

    /** Registration and event recheck share exactly the same monitor. */
    public synchronized boolean register(
            Ticket ticket, String user, String family, Runnable register, Runnable enqueueClose) {
        if (ticket.user != null) throw new IllegalStateException("already registered");
        if (!tickets.contains(ticket)
                || ticket.invalidated
                || ticket.pendingEvents.contains(new Subject(true, user))
                || ticket.pendingEvents.contains(new Subject(false, family))) {
            enqueueClose.run();
            tickets.remove(ticket);
            return false;
        }
        ticket.user = user;
        ticket.family = family;
        ticket.pendingEvents.clear();
        ticket.enqueueClose = enqueueClose;
        register.run();
        if (ticket.invalidated) {
            enqueueClose.run();
            return false;
        }
        return true;
    }

    public synchronized void closeFamily(String family) {
        invalidate(family, false);
    }

    public synchronized void closeUser(String user) {
        invalidate(user, true);
    }

    private void invalidate(String key, boolean user) {
        for (Ticket ticket : tickets) {
            if (ticket.user == null) {
                // Remember only events since this handshake began. Saturation fails closed.
                Subject subject = new Subject(user, key);
                if (!ticket.pendingEvents.contains(subject)) {
                    if (ticket.pendingEvents.size() >= MAX_PENDING_EVENTS) ticket.invalidated = true;
                    else ticket.pendingEvents.add(subject);
                }
            } else if (key.equals(user ? ticket.user : ticket.family) && !ticket.invalidated) {
                ticket.invalidated = true;
                ticket.enqueueClose.run();
            }
        }
    }

    public synchronized void release(Ticket ticket) {
        tickets.remove(ticket);
    }
}
