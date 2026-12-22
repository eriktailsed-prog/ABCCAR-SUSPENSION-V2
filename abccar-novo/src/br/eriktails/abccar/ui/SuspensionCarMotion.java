package br.eriktails.abccar.ui;

/**
 * Pure-Java state machine for the illustrative suspension body transition.
 *
 * <p>Keeps the current interpolated frame, the active target and a generation
 * token. Repeated status updates for the same target are idempotent while the
 * animation runs; switching to another target starts from the currently shown
 * frame without applying any stale completion.</p>
 */
public final class SuspensionCarMotion {

    private static final float EPSILON = 1e-5f;

    private int targetState = SuspensionCarMath.STATE_TUDO_BAIXO;
    private long generation;
    private boolean animating;

    private float currentAngle;
    private float currentTx;
    private float currentTy;

    private float startAngle;
    private float startTx;
    private float startTy;

    private float targetAngle;
    private float targetTx;
    private float targetTy;

    public int getTargetState() {
        return targetState;
    }

    public long getGeneration() {
        return generation;
    }

    public boolean isAnimating() {
        return animating;
    }

    public float getCurrentAngle() {
        return currentAngle;
    }

    public float getCurrentTx() {
        return currentTx;
    }

    public float getCurrentTy() {
        return currentTy;
    }

    public float getTargetAngle() {
        return targetAngle;
    }

    public float getTargetTx() {
        return targetTx;
    }

    public float getTargetTy() {
        return targetTy;
    }

    /**
     * Selects a visual state.
     *
     * @return {@code false} when the call was an idempotent no-op (same target
     *         with {@code animate=true} while already animating toward it or
     *         already settled there); {@code true} when a new transition/snap
     *         was started.
     */
    public boolean setState(int state, boolean animate) {
        SuspensionCarMath.Transform next = SuspensionCarMath.forState(state);
        if (animate && state == targetState) {
            if (animating || isAtTarget()) {
                return false;
            }
        }
        targetState = state;
        generation++;
        startAngle = currentAngle;
        startTx = currentTx;
        startTy = currentTy;
        targetAngle = next.angleRad;
        targetTx = next.tx;
        targetTy = next.ty;
        if (!animate) {
            currentAngle = targetAngle;
            currentTx = targetTx;
            currentTy = targetTy;
            animating = false;
            return true;
        }
        animating = !sameFrame(startAngle, startTx, startTy, targetAngle, targetTx, targetTy);
        if (!animating) {
            currentAngle = targetAngle;
            currentTx = targetTx;
            currentTy = targetTy;
        }
        return true;
    }

    /**
     * Applies an already-interpolated progress ({@code 0..1}) from the current
     * transition start toward its target. No-op when no transition is active.
     */
    public void applyProgress(float progress) {
        if (!animating) {
            return;
        }
        float p = progress <= 0f ? 0f : (progress >= 1f ? 1f : progress);
        currentAngle = startAngle + (targetAngle - startAngle) * p;
        currentTx = startTx + (targetTx - startTx) * p;
        currentTy = startTy + (targetTy - startTy) * p;
        if (p >= 1f) {
            animating = false;
        }
    }

    /** Finishes the active transition exactly at its target. */
    public void finish() {
        currentAngle = targetAngle;
        currentTx = targetTx;
        currentTy = targetTy;
        animating = false;
    }

    /** Cancels the active transition while keeping the currently shown frame. */
    public void cancel() {
        animating = false;
    }

    public boolean isAtTarget() {
        return sameFrame(currentAngle, currentTx, currentTy, targetAngle, targetTx, targetTy);
    }

    private static boolean sameFrame(float angleA, float txA, float tyA,
                                     float angleB, float txB, float tyB) {
        return Math.abs(angleA - angleB) <= EPSILON
                && Math.abs(txA - txB) <= EPSILON
                && Math.abs(tyA - tyB) <= EPSILON;
    }
}
