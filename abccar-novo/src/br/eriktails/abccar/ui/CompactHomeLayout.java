package br.eriktails.abccar.ui;

/**
 * Pure-Java dp budget for the approved compact home screen at the default
 * font size. It mirrors the fixed dimensions used by {@code MainActivity}
 * and the cqw values of ABC-Car-Preview-Animacao-Altura.html at the S23
 * Ultra width (384 dp), so the no-scroll fit can be verified offline.
 *
 * <p>S23 Ultra: 1440x3088 px at 600 dpi = 384x823 dp, with 125 px top
 * cutout/status inset and 56 px bottom navigation inset, leaving 775 dp of
 * usable height.</p>
 */
public final class CompactHomeLayout {

    public static final int TOP_BAR_DP = 58;

    public static final int S23_WIDTH_DP = 384;
    public static final int S23_HEIGHT_DP = 823;
    public static final int S23_TOP_INSET_DP = 33;
    public static final int S23_BOTTOM_INSET_DP = 15;
    public static final int S23_AVAILABLE_HEIGHT_DP = 775;

    /** Preview layers are 851x360 in the SVG scene. */
    public static final int CAR_SOURCE_WIDTH = 851;
    public static final int CAR_SOURCE_HEIGHT = 360;
    public static final int CAR_SCENE_WIDTH_DP = 384;
    public static final int CAR_SCENE_HEIGHT_DP =
            (int) Math.ceil(CAR_SCENE_WIDTH_DP * (double) CAR_SOURCE_HEIGHT / CAR_SOURCE_WIDTH);

    /** Preview .content padding: 3.45% of 384 dp = 13.25 dp. */
    public static final int BODY_PAD_H_DP = 13;
    public static final int BODY_PAD_BOTTOM_DP = 8;

    /** Preview axis header/buttons: 15.5cqw icon, 5.15cqw title, 13.4cqw buttons. */
    public static final int AXIS_HEADER_DP = 28;
    public static final int AXIS_HEADER_MARGIN_BOTTOM_DP = 11;
    public static final int DIR_ROW_DP = 52;
    public static final int DIR_ROW_GAP_DP = 6;
    public static final int AXIS_MARGIN_BOTTOM_DP = 18;

    /**
     * Preview actions/positions are inset by -1.1cqw relative to content:
     * 13.25 - 4.22 = 9.03 dp from the screen edge.
     */
    public static final int ACTION_SIDE_INSET_DP = 9;
    public static final int ACTION_ROW_DP = 48;
    public static final int ACTION_BUTTON_GAP_DP = 6;

    /** Preview actions::before / ::after rule: .50cqw (1.92 dp) and 3.15cqw gaps. */
    public static final int RULE_DP = 2;
    public static final int AXIS_TO_RULE_DP = 11;
    public static final int RULE_TO_ACTION_DP = 10;
    public static final int ACTION_TO_RULE_DP = 10;
    public static final int RULE_TO_MEMORY_DP = 11;

    public static final int MEMORY_ROW_DP = 48;
    public static final int MEMORY_BUTTON_GAP_DP = 6;

    /** Mirrors SportUi.bottomNav: 1 dp divider + 3/4 dp row padding + 58 dp item. */
    public static final int BOTTOM_NAV_DP = 66;

    public static final int MIN_TOUCH_DP = 48;

    private CompactHomeLayout() {
    }

    public static int axisHeightDp() {
        return AXIS_HEADER_DP + AXIS_HEADER_MARGIN_BOTTOM_DP
                + DIR_ROW_DP + DIR_ROW_GAP_DP + DIR_ROW_DP;
    }

    public static int bodyHeightDp() {
        return 2 * axisHeightDp() + AXIS_MARGIN_BOTTOM_DP
                + AXIS_TO_RULE_DP + RULE_DP + RULE_TO_ACTION_DP
                + ACTION_ROW_DP
                + ACTION_TO_RULE_DP + RULE_DP + RULE_TO_MEMORY_DP
                + MEMORY_ROW_DP
                + BODY_PAD_BOTTOM_DP;
    }

    public static int scrollContentHeightDp() {
        return CAR_SCENE_HEIGHT_DP + bodyHeightDp();
    }

    public static int totalHeightDp() {
        return TOP_BAR_DP + scrollContentHeightDp() + BOTTOM_NAV_DP;
    }

    public static int spareHeightOnS23Dp() {
        return S23_AVAILABLE_HEIGHT_DP - totalHeightDp();
    }

    public static boolean fitsS23Default() {
        return totalHeightDp() <= S23_AVAILABLE_HEIGHT_DP;
    }

    public static boolean touchTargetsMeetMinimum() {
        return DIR_ROW_DP >= MIN_TOUCH_DP
                && ACTION_ROW_DP >= MIN_TOUCH_DP
                && MEMORY_ROW_DP >= MIN_TOUCH_DP;
    }
}
