package br.eriktails.abccar.ui;

/**
 * Pure-Java copy of the approved suspension preview geometry
 * (ABC-Car-Preview-Animacao-Altura.html, script at the end of the file).
 *
 * <p>All illustrative heights are in centimetres and only describe the visual
 * selection, never telemetry or physical feedback from the module.</p>
 */
public final class SuspensionCarMath {

    /** HTML: const scale=2; front = cm * scale / 2. */
    public static final float SCALE = 2f;
    public static final float[] FRONT_CM = {0f, 4f, 7f, 10f};
    public static final float[] REAR_CM = {0f, 6f, 9f, 13f};
    public static final int STATE_TUDO_BAIXO = 0;
    public static final int STATE_MEMORIA_1 = 1;
    public static final int STATE_MEMORIA_2 = 2;
    public static final int STATE_MEMORIA_3 = 3;
    public static final int STATE_COUNT = 4;

    public static final float CM_TO_PX = 1.87f;
    public static final float AXLE_DISTANCE_PX = 503f;
    public static final float FRONT_AXLE_X = 182f;
    public static final float AXLE_Y = 230f;
    public static final float REAR_AXLE_X = FRONT_AXLE_X + AXLE_DISTANCE_PX;

    public static final long DURATION_MS = 850L;
    public static final long ORIGINAL_FADE_IN_DELAY_MS = 850L;
    public static final long ORIGINAL_FADE_MS = 160L;

    /** CSS transition: cubic-bezier(.35,.05,.20,1). */
    public static final float BEZIER_X1 = 0.35f;
    public static final float BEZIER_Y1 = 0.05f;
    public static final float BEZIER_X2 = 0.20f;
    public static final float BEZIER_Y2 = 1f;

    private SuspensionCarMath() {
    }

    public static final class Transform {
        public final float frontCm;
        public final float rearCm;
        public final float frontPx;
        public final float rearPx;
        public final float angleRad;
        public final float cos;
        public final float sin;
        public final float tx;
        public final float ty;

        public Transform(float frontCm, float rearCm, float frontPx, float rearPx,
                         float angleRad, float cos, float sin, float tx, float ty) {
            this.frontCm = frontCm;
            this.rearCm = rearCm;
            this.frontPx = frontPx;
            this.rearPx = rearPx;
            this.angleRad = angleRad;
            this.cos = cos;
            this.sin = sin;
            this.tx = tx;
            this.ty = ty;
        }

        /** SVG matrix(a b c d e f) = [cos, sin, -sin, cos, tx, ty]. */
        public float[] svgMatrix() {
            return new float[]{cos, sin, -sin, cos, tx, ty};
        }

        public float mapX(float x, float y) {
            return cos * x - sin * y + tx;
        }

        public float mapY(float x, float y) {
            return sin * x + cos * y + ty;
        }
    }

    public static Transform forState(int state) {
        if (state < 0 || state >= STATE_COUNT) {
            throw new IllegalArgumentException("Invalid visual state: " + state);
        }
        float frontKg = FRONT_CM[state] * SCALE / 2f;
        float rearKg = REAR_CM[state] * SCALE / 2f;
        return forCm(frontKg, rearKg);
    }

    public static Transform forCm(float frontCm, float rearCm) {
        float f = frontCm * CM_TO_PX;
        float r = rearCm * CM_TO_PX;
        double angle = Math.asin((f - r) / AXLE_DISTANCE_PX);
        float c = (float) Math.cos(angle);
        float sn = (float) Math.sin(angle);
        float tx = FRONT_AXLE_X - c * FRONT_AXLE_X + sn * AXLE_Y;
        float ty = AXLE_Y - f - sn * FRONT_AXLE_X - c * AXLE_Y;
        return new Transform(frontCm, rearCm, f, r, (float) angle, c, sn, tx, ty);
    }

    public static Transform forComponents(float angleRad, float tx, float ty) {
        float c = (float) Math.cos(angleRad);
        float sn = (float) Math.sin(angleRad);
        return new Transform(Float.NaN, Float.NaN, Float.NaN, Float.NaN, angleRad, c, sn, tx, ty);
    }

    /** Illustrative front/rear heights in cm for a given state. */
    public static float frontCm(int state) {
        return FRONT_CM[state] * SCALE / 2f;
    }

    public static float rearCm(int state) {
        return REAR_CM[state] * SCALE / 2f;
    }
}
