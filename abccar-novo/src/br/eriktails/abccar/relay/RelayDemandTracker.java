package br.eriktails.abccar.relay;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Tracks on-demand relay sessions requested by the watch app or tile.
 * Each client holds a short lease that must be renewed while it stays visible.
 * Pure Java so the expiry/cancellation behavior can be tested offline.
 */
public final class RelayDemandTracker {

    public static final long MIN_LEASE_MS = 5000L;
    public static final long MAX_LEASE_MS = 30000L;

    private static final class Demand {
        final String nodeId;
        final String clientId;
        long deadlineMs;

        Demand(String nodeId, String clientId, long deadlineMs) {
            this.nodeId = nodeId;
            this.clientId = clientId;
            this.deadlineMs = deadlineMs;
        }
    }

    private final Map<String, Demand> demands = new HashMap<>();

    public static long clampLease(long leaseMs) {
        if (leaseMs < MIN_LEASE_MS) return MIN_LEASE_MS;
        return Math.min(leaseMs, MAX_LEASE_MS);
    }

    private static String key(String nodeId, String clientId) {
        return (nodeId == null ? "" : nodeId) + "|" + (clientId == null ? "" : clientId);
    }

    /**
     * Registers or renews a client lease. A RENEW after expiry behaves like a
     * fresh START, which lets a watch recover after a temporary network loss.
     */
    public synchronized boolean addOrRenew(String nodeId, String clientId, long leaseMs, long nowMs) {
        if (nodeId == null || nodeId.trim().isEmpty()) return false;
        if (clientId == null || clientId.trim().isEmpty()) return false;
        prune(nowMs);
        String key = key(nodeId, clientId);
        long deadline = nowMs + clampLease(leaseMs);
        Demand existing = demands.get(key);
        if (existing != null) {
            existing.deadlineMs = deadline;
        } else {
            demands.put(key, new Demand(nodeId, clientId, deadline));
        }
        return true;
    }

    /** Removes one client. Returns true when that client was present and active. */
    public synchronized boolean end(String nodeId, String clientId, long nowMs) {
        prune(nowMs);
        return demands.remove(key(nodeId, clientId)) != null;
    }

    /** Removes expired leases. Returns true when anything expired. */
    public synchronized boolean prune(long nowMs) {
        boolean removed = false;
        Iterator<Map.Entry<String, Demand>> it = demands.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Demand> entry = it.next();
            Demand demand = entry.getValue();
            if (demand == null || nowMs - demand.deadlineMs >= 0L) {
                it.remove();
                removed = true;
            }
        }
        return removed;
    }

    public synchronized boolean hasAny(long nowMs) {
        prune(nowMs);
        return !demands.isEmpty();
    }

    public synchronized boolean hasDemandForNode(String nodeId, long nowMs) {
        prune(nowMs);
        if (nodeId == null || nodeId.trim().isEmpty()) return false;
        for (Demand demand : demands.values()) {
            if (nodeId.equals(demand.nodeId)) return true;
        }
        return false;
    }

    public synchronized boolean contains(String nodeId, String clientId, long nowMs) {
        prune(nowMs);
        return demands.containsKey(key(nodeId, clientId));
    }

    public synchronized int size(long nowMs) {
        prune(nowMs);
        return demands.size();
    }

    public synchronized long nextExpiry(long nowMs) {
        prune(nowMs);
        long next = Long.MAX_VALUE;
        for (Demand demand : demands.values()) {
            if (demand.deadlineMs < next) next = demand.deadlineMs;
        }
        return next;
    }

    /** Clears all leases; returns how many were active/expired still stored before clearing. */
    public synchronized int clear() {
        int count = demands.size();
        demands.clear();
        return count;
    }

    public synchronized List<String> snapshotKeys() {
        return new ArrayList<>(demands.keySet());
    }
}
