package br.eriktails.abccar.core;

/**
 * Pure-Java dispatch rule for the main screen "Tudo baixo" action.
 *
 * <p>Pulse mode off writes FULL_DOWN for each tap or hold-repeat tick.
 * Pulse mode on never writes FULL_DOWN: each tap or hold-repeat tick writes
 * FRONT_DOWN_PULSE followed by BACK_DOWN_PULSE, once each, into the existing
 * serialized transport queue. The screen owns the hold-repeat loop and keeps
 * repeating the selected mode's action while the button remains held; a
 * short tap sends just one action (one FULL_DOWN or one ordered pulse pair).</p>
 *
 * <p>The two pulses are queued in order by the transport; this class does
 * not claim the module applies them physically at the same instant.</p>
 */
public final class FullDownAction {

    /** Existing BLE write path, abstracted so tests can simulate its queue. */
    public interface Transport {
        boolean write(Command command);
    }

    public enum Outcome {
        FULL_DOWN_SENT,
        FULL_DOWN_FAILED,
        PULSE_PAIR_SENT,
        PULSE_FRONT_FAILED,
        PULSE_REAR_FAILED
    }

    private FullDownAction() {
    }

    /** Both modes repeat while held (one FULL_DOWN or one ordered pulse pair per tick). */
    public static boolean repeatsWhileHeld(boolean pulseEnabled) {
        return true;
    }

    /**
     * Sends the action for a tap/click/accessibility activation or one
     * hold-repeat tick.
     *
     * <p>With pulse on, a front enqueue failure aborts the pair before the
     * rear write; if the front was accepted and the rear fails, the partial
     * result is reported and nothing else is sent in that tick (no FULL_DOWN
     * fallback). A failed write is never replaced by any fallback command.</p>
     */
    public static Outcome sendTap(Transport transport, boolean pulseEnabled) {
        if (transport == null) {
            throw new IllegalArgumentException("transport == null");
        }
        if (!pulseEnabled) {
            return transport.write(Command.FULL_DOWN)
                    ? Outcome.FULL_DOWN_SENT
                    : Outcome.FULL_DOWN_FAILED;
        }
        if (!transport.write(Command.FRONT_DOWN_PULSE)) {
            return Outcome.PULSE_FRONT_FAILED;
        }
        if (!transport.write(Command.BACK_DOWN_PULSE)) {
            return Outcome.PULSE_REAR_FAILED;
        }
        return Outcome.PULSE_PAIR_SENT;
    }
}
