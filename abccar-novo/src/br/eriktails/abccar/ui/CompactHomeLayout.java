package br.eriktails.abccar.ui;

/**
 * Pure-Java dp budget for the compact home screen shown at the default font
 * size. It mirrors the fixed dimensions used by {@code MainActivity} so the
 * no-scroll fit can be checked offline without Android, BLE or a device.
 *
 * <p>Values are dp on the S23 Ultra (1440x3088 px at 600 dpi: 384x823 dp,
 * with 125 px top cutout/status inset and 56 px bottom navigation inset,
 * leaving 775 dp of usable height).</p>
 */
public final class CompactHomeLayout {

    public static final int TOP_BAR_DP = 58;
    public static final int HERO_DP = 136;

    public static final int BODY_PAD_H_DP = 12;
    public static final int BODY_PAD_TOP_DP = 8;
    public static final int BODY_PAD_BOTTOM_DP = 10;

    public static final int AXIS_HEADER_DP = 26;
    public static final int AXIS_HEADER_MARGIN_BOTTOM_DP = 5;
    public static final int DIR_ROW_DP = 53;
    public static final int DIR_ROW_GAP_DP = 6;
    public static final int AXIS_MARGIN_BOTTOM_DP = 15;

    public static final int ACTION_ROW_DP = 52;
    public static final int ACTION_MARGIN_BOTTOM_DP = 9;

    public static final int MEMORY_ROW_DP = 52;
    public static final int MEMORY_HINT_MARGIN_TOP_DP = 5;
    public static final int MEMORY_HINT_DP = 15;

    /** Mirrors SportUi.bottomNav: 1 dp divider + 3/4 dp row padding + 58 dp item. */
    public static final int BOTTOM_NAV_DP = 66;

    public static final int MIN_TOUCH_DP = 48;

    public static final int S23_WIDTH_DP = 384;
    public static final int S23_HEIGHT_DP = 823;
    public static final int S23_TOP_INSET_DP = 33;
    public static final int S23_BOTTOM_INSET_DP = 15;
    public static final int S23_AVAILABLE_HEIGHT_DP = 775;

    private CompactHomeLayout() {
    }

    public static int axisHeightDp() {
        return AXIS_HEADER_DP + AXIS_HEADER_MARGIN_BOTTOM_DP
                + DIR_ROW_DP + DIR_ROW_GAP_DP + DIR_ROW_DP + AXIS_MARGIN_BOTTOM_DP;
    }

    public static int actionRowHeightDp() {
        return ACTION_ROW_DP + ACTION_MARGIN_BOTTOM_DP;
    }

    public static int memoryHeightDp() {
        return MEMORY_ROW_DP + MEMORY_HINT_MARGIN_TOP_DP + MEMORY_HINT_DP;
    }

    public static int bodyHeightDp() {
        return BODY_PAD_TOP_DP + 2 * axisHeightDp() + actionRowHeightDp()
                + memoryHeightDp() + BODY_PAD_BOTTOM_DP;
    }

    public static int scrollContentHeightDp() {
        return HERO_DP + bodyHeightDp();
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

    /** Previous full-width hero: 851x360 scaled to the S23's 384 dp width. */
    public static int previousHeroHeightDp() {
        return (int) Math.round(S23_WIDTH_DP * 360.0 / 851.0);
    }

    public static boolean heroIsSmallerThanPrevious() {
        return HERO_DP < previousHeroHeightDp();
    }

    public static boolean touchTargetsMeetMinimum() {
        return DIR_ROW_DP >= MIN_TOUCH_DP
                && ACTION_ROW_DP >= MIN_TOUCH_DP
                && MEMORY_ROW_DP >= MIN_TOUCH_DP;
    }
}
