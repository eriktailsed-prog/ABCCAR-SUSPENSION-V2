import java.nio.charset.StandardCharsets;

import br.eriktails.abccar.relay.RelayDemandTracker;
import br.eriktails.abccar.relay.RelayProtocol;
import br.eriktails.abccar.relay.RelayRetryPolicy;
import br.eriktails.abccar.relay.RelayStatusCoalescer;
import br.eriktails.abccar.watch.WatchRelayProtocol;

/**
 * Offline tests and deterministic simulation for the on-demand watch relay:
 * lease expiry, bounded backoff, status coalescing, app/tile lifecycle and
 * no background reconnections or messages when idle.
 */
public class OnDemandRelayOfflineTest {

    private static int checks = 0;

    public static void main(String[] args) {
        testSessionProtocol();
        testDemandTracker();
        testRetryPolicy();
        testStatusCoalescer();
        testIdleHasZeroActivity();
        testOpenClosePhoneApp();
        testWatchNetworkLossBoundedRetriesAndRecovery();
        testWatchNetworkRecoveryBeforeExhaustion();
        testLeaseExpiryAndRenewal();
        testTileLifecycleAndReadyGate();
        testExplicitDisconnectSuppression();
        if (checks == 0) throw new AssertionError("No checks executed");
        System.out.println("ON_DEMAND_RELAY_TESTS_OK (" + checks + " checks)");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    private static void eq(Object expected, Object actual, String message) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + " expected=" + expected + " actual=" + actual);
        }
    }

    private static String str(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static void testSessionProtocol() {
        byte[] start = RelayProtocol.encodeSession("start", " app ", 20000L);
        eq("START|app|20000", str(start), "phone encode session start");
        String[] decoded = RelayProtocol.decodeSession(start);
        check(decoded != null, "phone decodes session start");
        eq("START", decoded[0], "decoded action");
        eq("app", decoded[1], "decoded client");
        eq("20000", decoded[2], "decoded lease");

        byte[] watchStart = WatchRelayProtocol.encodeSession("RENEW", "tile", 1234L);
        String[] cross = RelayProtocol.decodeSession(watchStart);
        check(cross != null, "phone decodes watch session bytes");
        eq("RENEW", cross[0], "cross action");
        eq("tile", cross[1], "cross client");
        eq("1234", cross[2], "cross lease");

        eq("END|tile|0", str(WatchRelayProtocol.encodeSession("END", "tile", 1234L)), "end leases ignored");
        check(WatchRelayProtocol.encodeSession("START", "app", 0L) == null, "start requires lease");
        check(WatchRelayProtocol.encodeSession("NOPE", "app", 1000L) == null, "invalid action rejected");
        check(RelayProtocol.decodeSession("START|app|abc".getBytes(StandardCharsets.UTF_8)) == null,
                "malformed lease rejected");
        check(RelayProtocol.decodeSession("RENEW|app|0".getBytes(StandardCharsets.UTF_8)) == null,
                "zero renew rejected");
        check(RelayProtocol.decodeSession(new byte[0]) == null, "empty session rejected");
        check(RelayProtocol.decodeSession("START|app|10".getBytes(StandardCharsets.UTF_8)) != null,
                "minimal positive lease accepted");
        check(RelayProtocol.decodeSession("END|app|10".getBytes(StandardCharsets.UTF_8)) != null,
                "end with nonzero lease accepted");
    }

    private static void testDemandTracker() {
        RelayDemandTracker tracker = new RelayDemandTracker();
        long t0 = 1000L;
        check(!tracker.hasAny(t0), "new tracker empty");
        check(tracker.addOrRenew("phone", "app", 20000L, t0), "start app lease");
        check(tracker.hasAny(t0), "active after start");
        check(tracker.hasDemandForNode("phone", t0), "node demand present");
        check(!tracker.hasDemandForNode("other", t0), "other node absent");
        eq(t0 + 20000L, tracker.nextExpiry(t0), "lease deadline");

        check(tracker.addOrRenew("phone", "tile", 20000L, t0 + 5000L), "start tile lease");
        eq(2, tracker.size(t0 + 5000L), "two independent clients");
        check(tracker.end("phone", "app", t0 + 6000L), "end app");
        check(!tracker.end("phone", "app", t0 + 6000L), "double end is no-op");
        check(tracker.hasAny(t0 + 6000L), "tile demand keeps session");
        eq(t0 + 25000L, tracker.nextExpiry(t0 + 6000L), "next expiry is tile deadline");

        // Renewal extends an existing lease; expiry removes it even without END.
        check(tracker.addOrRenew("phone", "tile", 30000L, t0 + 10000L), "renew tile");
        eq(t0 + 40000L, tracker.nextExpiry(t0 + 10000L), "renewed deadline");
        check(!tracker.prune(t0 + 39999L), "not expired before deadline");
        check(tracker.prune(t0 + 40000L), "expired at deadline");
        check(!tracker.hasAny(t0 + 40000L), "empty after expiry");

        // Lease clamps prevent forever leases and too-short chatter windows.
        tracker.addOrRenew("phone", "app", 999999L, t0);
        eq(t0 + RelayDemandTracker.MAX_LEASE_MS, tracker.nextExpiry(t0), "lease clamped to max");
        tracker.clear();
        tracker.addOrRenew("phone", "app", 1L, t0);
        eq(t0 + RelayDemandTracker.MIN_LEASE_MS, tracker.nextExpiry(t0), "lease clamped to min");
        eq(1, tracker.clear(), "clear reports count");
        check(!tracker.hasAny(t0), "cleared tracker empty");
    }

    private static void testRetryPolicy() {
        RelayRetryPolicy policy = new RelayRetryPolicy();
        eq(5, policy.maxAttempts(), "default max attempts");
        eq(2000L, policy.delayForAttempt(0), "attempt 0 delay");
        eq(4000L, policy.delayForAttempt(1), "attempt 1 delay");
        eq(8000L, policy.delayForAttempt(2), "attempt 2 delay");
        eq(16000L, policy.delayForAttempt(3), "attempt 3 delay");
        eq(30000L, policy.delayForAttempt(4), "attempt 4 capped delay");
        eq(-1L, policy.delayForAttempt(5), "exhausted returns -1");
        eq(-1L, policy.delayForAttempt(-1), "negative attempt rejected");
        RelayRetryPolicy small = new RelayRetryPolicy(2, 1000L, 1500L);
        eq(1000L, small.delayForAttempt(0), "custom base");
        eq(1500L, small.delayForAttempt(1), "custom cap");
        eq(-1L, small.delayForAttempt(2), "custom exhaustion");
    }

    private static void testStatusCoalescer() {
        eq("CONNECTING", RelayStatusCoalescer.normalize("DISCOVERING"), "discovering normalized");
        eq("CONNECTING", RelayStatusCoalescer.normalize("scanning"), "scanning normalized");
        eq("READY", RelayStatusCoalescer.normalize(" ready "), "ready normalized");
        eq("UNKNOWN", RelayStatusCoalescer.normalize("weird"), "unknown normalized");

        eq("CONNECTING", RelayStatusCoalescer.effectiveState("ERROR", true, true, false),
                "retry pending hides transient error");
        eq("ERROR", RelayStatusCoalescer.effectiveState("ERROR", true, false, true),
                "exhausted retries surface error");
        eq("CONNECTING", RelayStatusCoalescer.effectiveState("DISCONNECTED", true, true, false),
                "disconnect with retry is connecting");
        eq("READY", RelayStatusCoalescer.effectiveState("READY", true, false, false), "ready passes");

        RelayStatusCoalescer c = new RelayStatusCoalescer();
        check(c.shouldSend("n1", "READY"), "first ready sent");
        check(!c.shouldSend("n1", "READY"), "duplicate ready suppressed");
        check(c.shouldSend("n1", "CONNECTING"), "change sent after ready");
        check(!c.shouldSend("n1", "CONNECTING"), "duplicate connecting suppressed");
        check(!c.shouldSend("n1", "DISCOVERING"), "discovering coalesced as connecting");
        check(c.shouldSend("n2", "READY"), "per-node dedup independent");
        c.clear("n1");
        check(c.shouldSend("n1", "READY"), "cleared node gets fresh status");
        c.clearAll();
        int sent = 0;
        String[] flapping = {"CONNECTING", "ERROR", "DISCOVERING", "ERROR", "SCANNING", "CONNECTING"};
        for (String raw : flapping) {
            String effective = RelayStatusCoalescer.effectiveState(raw, true, true, false);
            if (c.shouldSend("n1", effective)) sent++;
        }
        eq(1, sent, "flapping retry cycle coalesces to one CONNECTING");
        String finalState = RelayStatusCoalescer.effectiveState("ERROR", true, false, true);
        check(c.shouldSend("n1", finalState), "single final ERROR sent");
        check(!c.shouldSend("n1", "ERROR"), "final ERROR not repeated");
    }

    private static void testIdleHasZeroActivity() {
        Sim sim = new Sim();
        sim.advance(3L * 60L * 60L * 1000L);
        eq(0, sim.connectCalls, "idle: zero connections");
        eq(0, sim.statusMessages, "idle: zero status messages");
        eq(0, sim.timersActive(), "idle: zero timers");
        eq(0, sim.commands, "idle: zero commands");
    }

    private static void testOpenClosePhoneApp() {
        Sim sim = new Sim();
        sim.openApp();
        eq(1, sim.connectCalls, "opening app connects once");
        check(sim.bleReady, "app connected");
        sim.commandExplicit();
        eq(1, sim.commands, "explicit app/widget command still works");
        sim.advance(60_000L);
        eq(1, sim.connectCalls, "foreground does not spin reconnects");
        eq(0, sim.statusMessages, "no watch status without watch session");
        sim.closeApp();
        eq(1, sim.disconnectCalls, "closing app disconnects");
        check(!sim.bleReady, "ble disconnected after closing app");
        sim.advance(3L * 60L * 60L * 1000L);
        eq(1, sim.connectCalls, "background idle: zero reconnects after close");
        eq(1, sim.disconnectCalls, "no extra disconnects");
        eq(0, sim.statusMessages, "background idle: zero status messages");
        eq(0, sim.timersActive(), "background idle: zero timers");
    }

    private static void testWatchNetworkLossBoundedRetriesAndRecovery() {
        Sim sim = new Sim();
        sim.autoRenew = true;
        sim.startWatch("phone", "app", 20000L);
        eq(1, sim.connectCalls, "watch session opens connection");
        eq(1, sim.statusMessages, "READY sent once");
        eq("READY", sim.lastSentStatus, "last status ready");

        sim.networkAvailable = false;
        sim.dropConnection();
        eq(2, sim.statusMessages, "loss emits CONNECTING once (after initial READY)");
        eq("CONNECTING", sim.coalescer.lastSent("watch"), "watch sees connecting");

        // First retry after 2s, then 4s, 8s, 16s, 30s; all failures are coalesced.
        sim.advance(1999L);
        eq(1, sim.connectCalls, "no retry before backoff delay");
        sim.advance(1L);
        eq(2, sim.connectCalls, "first retry at 2s");
        eq(2, sim.statusMessages, "failed retry sends no duplicate status");
        sim.advance(4000L);
        eq(3, sim.connectCalls, "second retry at 6s");
        sim.advance(8000L);
        eq(4, sim.connectCalls, "third retry at 14s");
        sim.advance(16000L);
        eq(5, sim.connectCalls, "fourth retry at 30s");
        sim.advance(30000L);
        eq(6, sim.connectCalls, "fifth retry at 60s");
        eq(3, sim.statusMessages, "exhaustion sends single ERROR");
        eq("ERROR", sim.coalescer.lastSent("watch"), "watch sees final error");
        sim.advance(3L * 60L * 60L * 1000L);
        eq(6, sim.connectCalls, "no retries after exhaustion");
        eq(3, sim.statusMessages, "no messages after exhaustion");
        check(!sim.retryScheduled, "no retry timer after exhaustion");

        // Recovery on reopening the watch app: fresh START resets retries/dedup.
        sim.endWatch("phone", "app");
        eq(0, sim.timersActive(), "END after exhaustion cancels lease timers");
        sim.networkAvailable = true;
        sim.startWatch("phone", "app", 20000L);
        eq(7, sim.connectCalls, "new session after exhaustion connects again");
        eq(4, sim.statusMessages, "new READY sent after reopen");
        eq("READY", sim.lastSentStatus, "recovered ready");
        sim.endWatch("phone", "app");
        check(!sim.serviceRunning, "service stopped after last END");
        check(!sim.bleReady, "module disconnected after last END");
    }

    private static void testWatchNetworkRecoveryBeforeExhaustion() {
        Sim sim = new Sim();
        sim.networkAvailable = false;
        sim.startWatch("phone", "app", 20000L);
        // Keep renewing the lease while the phone retries.
        sim.advance(2000L);
        sim.renewWatch("phone", "app", 20000L);
        eq(1, sim.statusMessages, "only CONNECTING while retrying");
        sim.networkAvailable = true;
        sim.advance(4000L); // next backoff retry at +6s from loss
        eq("READY", sim.lastSentStatus, "network recovery reaches READY");
        eq(2, sim.statusMessages, "READY after connect, no ERROR spam");
        sim.endWatch("phone", "app");
        eq(0, sim.timersActive(), "all timers cancelled on END");
        sim.advance(60_000L);
        eq(0, sim.timersActive(), "no lingering renewal/expiry timers after END");
    }

    private static void testLeaseExpiryAndRenewal() {
        Sim sim = new Sim();
        sim.startWatch("phone", "app", 20000L);
        eq(1, sim.connectCalls, "initial connect");
        sim.advance(8000L);
        sim.renewWatch("phone", "app", 20000L);
        sim.advance(8000L);
        sim.renewWatch("phone", "app", 20000L);
        sim.advance(30000L); // t=46s, last renewal at 16s => expires at 36s... wait renew at 16 extends to 36
        // At t=36 lease expired; renewal was not sent after 16s, so session must be gone.
        // Use a fresh simulation to assert exact expiry timing.
        Sim exact = new Sim();
        exact.startWatch("phone", "app", 20000L);
        exact.advance(19999L);
        check(exact.trackerActive(), "lease active 1ms before deadline");
        eq(1, exact.statusMessages, "no extra lease message");
        exact.advance(1L);
        check(!exact.trackerActive(), "lease expires at deadline");
        check(!exact.serviceRunning, "service stops at lease expiry");
        check(!exact.bleReady, "disconnects at lease expiry when app background");
        eq(0, exact.timersActive(), "no timers after lease expiry");
        exact.advance(3L * 60L * 60L * 1000L);
        eq(1, exact.connectCalls, "no reconnect after lease expiry");
        eq(1, exact.statusMessages, "no status after lease expiry");
    }

    private static void testTileLifecycleAndReadyGate() {
        Sim sim = new Sim();
        sim.networkAvailable = false;
        sim.startTile();
        eq(1, sim.connectCalls, "tile enter requests one connection");
        eq("CONNECTING", sim.coalescer.lastSent("watch"), "tile shows connecting");
        check(!sim.commandExplicit(), "tap while connecting sends no command");
        eq(0, sim.commands, "no queued command before READY");
        sim.advance(2000L); // retry while tile renews lease
        sim.renewTile();
        sim.networkAvailable = true;
        sim.advance(4000L); // retry succeeds
        eq("READY", sim.lastSentStatus, "tile receives READY");
        eq(0, sim.commands, "connection becoming READY never runs a delayed command");
        check(sim.commandExplicit(), "fresh explicit tap after READY works");
        eq(1, sim.commands, "one explicit command executed");
        int statusBeforeLeave = sim.statusMessages;
        int connectsBeforeLeave = sim.connectCalls;
        sim.endTile();
        check(!sim.serviceRunning, "tile leave stops service");
        check(!sim.bleReady, "tile leave disconnects");
        eq(0, sim.timersActive(), "tile leave cancels retry/lease timers");
        sim.advance(60_000L);
        eq(connectsBeforeLeave, sim.connectCalls, "offscreen tile has no polling/reconnect");
        eq(statusBeforeLeave, sim.statusMessages, "offscreen tile sends/receives no status");
        check(!sim.commandExplicit(), "stale command after tile leave rejected");
        eq(1, sim.commands, "no command executed after tile offscreen");
    }

    private static void testExplicitDisconnectSuppression() {
        Sim sim = new Sim();
        sim.openApp();
        sim.startWatch("phone", "app", 20000L);
        eq("READY", sim.lastSentStatus, "connected before explicit disconnect");
        sim.statusMessages = 0;
        sim.explicitDisconnect();
        check(sim.suppressed, "disconnect suppresses reconnection");
        eq(0, sim.timersActive(), "explicit disconnect cancels timers");
        check(!sim.bleReady, "explicit disconnect drops BLE");
        int connectsBefore = sim.connectCalls;
        sim.statusMessages = 0;
        sim.startWatch("phone", "app", 20000L);
        eq(connectsBefore, sim.connectCalls, "watch demand cannot undo explicit disconnect");
        eq(1, sim.statusMessages, "watch gets DISCONNECTED once while suppressed");
        sim.renewWatch("phone", "app", 20000L);
        sim.renewWatch("phone", "app", 20000L);
        eq(1, sim.statusMessages, "suppressed renewals do not repeat status");
        sim.advance(3L * 60L * 60L * 1000L);
        eq(0, sim.timersActive(), "suppressed session leaves no timers");
        eq(connectsBefore, sim.connectCalls, "no background reconnection while suppressed");

        // Returning to the phone app clears suppression and allows on-demand use again.
        sim.closeApp();
        sim.openApp();
        sim.startWatch("phone", "app", 20000L);
        check(sim.connectCalls > connectsBefore, "app resume re-enables connection");
        eq("READY", sim.lastSentStatus, "recovers after returning to app");
    }

    /**
     * Deterministic model of the Android on-demand coordinator + relay service.
     * Uses the production tracker/retry/coalescer classes with a fake clock and
     * fake BLE radio/Data Layer counters.
     */
    private static final class Sim {
        long now = 0L;
        final RelayDemandTracker tracker = new RelayDemandTracker();
        final RelayRetryPolicy retryPolicy = new RelayRetryPolicy();
        final RelayStatusCoalescer coalescer = new RelayStatusCoalescer();

        boolean appForeground;
        boolean suppressed;
        boolean serviceRunning;
        boolean bleReady;
        boolean networkAvailable = true;
        boolean retryScheduled;
        long nextRetryAt = -1L;
        int retryAttempt;
        boolean retriesExhausted;
        long expiryAt = -1L;
        boolean autoRenew;
        long nextRenewAt = -1L;

        int connectCalls;
        int disconnectCalls;
        int statusMessages;
        int commands;
        String lastSentStatus;

        boolean trackerActive() {
            return tracker.hasAny(now);
        }

        int timersActive() {
            int count = retryScheduled && nextRetryAt >= 0L ? 1 : 0;
            if (expiryAt >= 0L && trackerActive()) count++;
            return count;
        }

        void markStatus(String effective) {
            if (coalescer.shouldSend("watch", effective)) {
                statusMessages++;
                lastSentStatus = effective;
            }
        }

        void emit(String raw) {
            boolean demand = tracker.hasAny(now);
            String effective = RelayStatusCoalescer.effectiveState(
                    raw, demand, retryScheduled, retriesExhausted);
            markStatus(effective);
        }

        void scheduleExpiry() {
            expiryAt = tracker.nextExpiry(now);
            if (expiryAt == Long.MAX_VALUE) expiryAt = -1L;
        }

        void cancelRetry() {
            retryScheduled = false;
            nextRetryAt = -1L;
        }

        void resetRetry() {
            cancelRetry();
            retryAttempt = 0;
            retriesExhausted = false;
        }

        void openApp() {
            appForeground = true;
            suppressed = false;
            if (!bleReady) {
                connectCalls++;
                bleReady = networkAvailable;
            }
        }

        void closeApp() {
            appForeground = false;
            if (!tracker.hasAny(now)) {
                serviceRunning = false;
                cancelRetry();
                if (bleReady) {
                    bleReady = false;
                    disconnectCalls++;
                }
            }
        }

        void explicitDisconnect() {
            suppressed = true;
            tracker.clear();
            cancelRetry();
            expiryAt = -1L;
            nextRenewAt = -1L;
            retriesExhausted = false;
            retryAttempt = 0;
            serviceRunning = false;
            if (bleReady) {
                bleReady = false;
                disconnectCalls++;
            }
            coalescer.clearAll();
        }

        void startWatch(String nodeId, String clientId, long leaseMs) {
            session(nodeId, clientId, "START", leaseMs);
        }

        void renewWatch(String nodeId, String clientId, long leaseMs) {
            session(nodeId, clientId, "RENEW", leaseMs);
        }

        void endWatch(String nodeId, String clientId) {
            session(nodeId, clientId, "END", 0L);
        }

        void startTile() {
            startWatch("phone", "tile", 20000L);
        }

        void renewTile() {
            renewWatch("phone", "tile", 20000L);
        }

        void endTile() {
            endWatch("phone", "tile");
        }

        private void session(String nodeId, String clientId, String action, long leaseMs) {
            if ("END".equals(action)) {
                if (tracker.end(nodeId, clientId, now)) {
                    scheduleExpiry();
                    if (!tracker.hasAny(now)) {
                        stopForNoDemand();
                    }
                }
                return;
            }
            if (suppressed) {
                String effective = RelayStatusCoalescer.effectiveState(
                        "DISCONNECTED", true, false, false);
                markStatus(effective);
                return;
            }
            boolean existed = tracker.contains(nodeId, clientId, now);
            if (!tracker.addOrRenew(nodeId, clientId, leaseMs, now)) return;
            scheduleExpiry();
            if (autoRenew && nextRenewAt < 0L && tracker.hasAny(now)) {
                nextRenewAt = now + 8000L;
            }
            boolean fresh = "START".equals(action) || !existed;
            if (fresh) {
                resetRetry();
                serviceRunning = true;
                coalescer.clear("watch");
                if (!bleReady) {
                    attemptConnect();
                } else {
                    emit("READY");
                }
            } else if (!serviceRunning) {
                resetRetry();
                serviceRunning = true;
                if (!bleReady) attemptConnect();
                else emit("READY");
            }
        }

        private void stopForNoDemand() {
            serviceRunning = false;
            cancelRetry();
            expiryAt = -1L;
            nextRenewAt = -1L;
            retriesExhausted = false;
            retryAttempt = 0;
            coalescer.clearAll();
            if (!appForeground && bleReady) {
                bleReady = false;
                disconnectCalls++;
            }
        }

        private void attemptConnect() {
            if (!tracker.hasAny(now) || suppressed) return;
            connectCalls++;
            if (!networkAvailable) {
                bleReady = false;
                handleFailure();
                return;
            }
            bleReady = true;
            resetRetry();
            emit("READY");
        }

        private void dropConnection() {
            if (!tracker.hasAny(now)) return;
            bleReady = false;
            handleFailure();
        }

        private void handleFailure() {
            if (!tracker.hasAny(now)) {
                cancelRetry();
                return;
            }
            if (retryScheduled) {
                emit("CONNECTING");
                return;
            }
            long delay = retryPolicy.delayForAttempt(retryAttempt);
            if (delay < 0L) {
                retriesExhausted = true;
                emit("ERROR");
                return;
            }
            retryAttempt++;
            retryScheduled = true;
            nextRetryAt = now + delay;
            emit("CONNECTING");
        }

        boolean commandExplicit() {
            if (!appForeground && !tracker.hasDemandForNode("phone", now)) return false;
            if (!bleReady) return false;
            commands++;
            return true;
        }

        void advance(long deltaMs) {
            long target = now + deltaMs;
            while (true) {
                long next = Long.MAX_VALUE;
                if (expiryAt >= 0L && expiryAt <= target) next = Math.min(next, expiryAt);
                if (retryScheduled && nextRetryAt >= 0L && nextRetryAt <= target) {
                    next = Math.min(next, nextRetryAt);
                }
                if (autoRenew && nextRenewAt >= 0L && nextRenewAt <= target && trackerActive()) {
                    next = Math.min(next, nextRenewAt);
                }
                if (next == Long.MAX_VALUE) break;
                now = next;
                if (expiryAt >= 0L && expiryAt <= now) {
                    expiryAt = -1L;
                    boolean changed = tracker.prune(now);
                    if (tracker.hasAny(now)) {
                        scheduleExpiry();
                    } else if (changed) {
                        stopForNoDemand();
                    }
                }
                if (retryScheduled && nextRetryAt >= 0L && nextRetryAt <= now) {
                    cancelRetry();
                    if (tracker.hasAny(now) && !suppressed && serviceRunning) {
                        attemptConnect();
                    }
                }
                if (autoRenew && nextRenewAt >= 0L && nextRenewAt <= now) {
                    nextRenewAt = -1L;
                    if (tracker.hasAny(now) && !suppressed) {
                        session("phone", "app", "RENEW", 20000L);
                        if (tracker.hasAny(now)) nextRenewAt = now + 8000L;
                    }
                }
            }
            now = target;
        }
    }
}
