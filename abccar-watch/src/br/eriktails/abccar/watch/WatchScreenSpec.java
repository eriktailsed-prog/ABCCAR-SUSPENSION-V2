package br.eriktails.abccar.watch;

/**
 * Pure-Java geometry, palette and copy for the round Wear OS main screen.
 *
 * <p>Every length is expressed in "u" = 1% of the round face diameter, matching
 * the cqw scale of the approved HTML preview. Keeping the spec free of Android
 * imports lets the same numbers drive both the native view and the offline
 * visual test.</p>
 */
public final class WatchScreenSpec {

    private WatchScreenSpec() {
    }

    public static final int COLOR_BG = 0xFF050505;
    public static final int COLOR_BRAND = 0xFFFFD500;
    public static final int COLOR_TITLE = 0xFFF7F7F7;
    public static final int COLOR_MEM_TEXT = 0xFFFFDA00;
    public static final int COLOR_MEM_BORDER = 0xFF8B8B90;
    public static final int COLOR_MEM_TOP = 0xFF272727;
    public static final int COLOR_MEM_BOTTOM = 0xFF0D0D0D;
    public static final int COLOR_MEM_ACTIVE_BORDER = 0xFFFFD500;
    public static final int COLOR_MEM_ACTIVE_TOP = 0xFF514201;
    public static final int COLOR_MEM_ACTIVE_BOTTOM = 0xFF191300;
    public static final int COLOR_DOWN_BORDER = 0xFFFF2335;
    public static final int COLOR_DOWN_BG = 0xFF36060B;
    public static final int COLOR_DOWN_PRESSED = 0xFF5A0B14;
    public static final int COLOR_DOWN_TEXT = 0xFFFFFFFF;
    public static final int COLOR_DOWN_ICON = 0xFFFF263B;
    public static final int COLOR_HINT = 0xFFB1B1B5;
    public static final int COLOR_FEEDBACK_MUTED = 0xFF9AA8BC;
    public static final int COLOR_DISCONNECTED = 0xFFFF5C5C;

    public static final String TITLE = "Memórias";
    public static final String DOWN_LABEL = "Descer tudo";
    public static final String HINT_TAP = "Toque para descer";
    public static final String BRAND_WORD = "ABCcar";
    public static final String BRAND_SUB = "AIR SUSPENSION";
    public static final String CONNECTION_FALLBACK = "● Sem conexão";
    public static final String FEEDBACK_FALLBACK = "Último: —";
    public static final String[] MEMORY_LABELS = {"1", "2", "3"};

    // Vertical rhythm (u).
    public static final float TOP_PAD = 6.5f;
    public static final float CONNECTION_HEIGHT = 5.6f;
    public static final float CONNECTION_GAP = 1.2f;
    public static final float BRAND_HEIGHT = 10.5f;
    public static final float TITLE_TOP_GAP = 3.2f;
    public static final float TITLE_HEIGHT = 8.0f;
    public static final float TITLE_BOTTOM_GAP = 3.5f;
    public static final float MEMORY_SIZE = 23.0f;
    public static final float MEMORY_GAP = 2.1f;
    public static final float DOWN_TOP_GAP = 4.0f;
    public static final float DOWN_WIDTH = 61.0f;
    public static final float DOWN_HEIGHT = 13.5f;
    public static final float HINT_TOP_GAP = 1.8f;
    public static final float HINT_HEIGHT = 5.2f;
    public static final float FEEDBACK_TOP_GAP = 0.5f;
    public static final float FEEDBACK_HEIGHT = 5.0f;

    // Text and icon sizes (u).
    public static final float CONNECTION_TEXT = 4.3f;
    public static final float BRAND_MARK = 9.7f;
    public static final float BRAND_GAP = 2.0f;
    public static final float BRAND_WORD_SIZE = 7.1f;
    public static final float BRAND_SUB_SIZE = 1.8f;
    public static final float BRAND_SUB_GAP = 0.8f;
    public static final float TITLE_TEXT = 6.4f;
    public static final float MEMORY_TEXT = 13.3f;
    public static final float DOWN_TEXT = 5.9f;
    public static final float DOWN_ICON = 7.0f;
    public static final float DOWN_ICON_GAP = 2.0f;
    public static final float HINT_TEXT = 4.0f;
    public static final float FEEDBACK_TEXT = 3.8f;

    // Horizontal boxes (u).
    public static final float CONNECTION_LEFT = 26.0f;
    public static final float CONNECTION_RIGHT = 74.0f;
    public static final float BRAND_LEFT = 16.5f;
    public static final float BRAND_RIGHT = 83.5f;
    public static final float TITLE_LEFT = 20.0f;
    public static final float TITLE_RIGHT = 80.0f;
    public static final float HINT_LEFT = 18.0f;
    public static final float HINT_RIGHT = 82.0f;
    public static final float FEEDBACK_LEFT = 24.0f;
    public static final float FEEDBACK_RIGHT = 76.0f;

    public static final class Box {
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        public Box(float left, float top, float right, float bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public float width() {
            return right - left;
        }

        public float height() {
            return bottom - top;
        }

        public float centerX() {
            return (left + right) / 2f;
        }

        public float centerY() {
            return (top + bottom) / 2f;
        }
    }

    public static final class Layout {
        public final int width;
        public final int height;
        public final float diameter;
        public final float unit;
        public final float centerX;
        public final float centerY;

        public final Box connection;
        public final Box brand;
        public final Box title;
        public final Box memoryOne;
        public final Box memoryTwo;
        public final Box memoryThree;
        public final Box down;
        public final Box hint;
        public final Box feedback;

        public final float connectionText;
        public final float brandMark;
        public final float brandGap;
        public final float brandWord;
        public final float brandSub;
        public final float brandSubGap;
        public final float titleText;
        public final float memoryText;
        public final float memoryStroke;
        public final float memoryActiveStroke;
        public final float downText;
        public final float downIcon;
        public final float downGap;
        public final float downStroke;
        public final float downRadius;
        public final float hintText;
        public final float feedbackText;

        Layout(int width, int height, float diameter, float unit, float originX, float originY) {
            this.width = width;
            this.height = height;
            this.diameter = diameter;
            this.unit = unit;
            this.centerX = originX + diameter / 2f;
            this.centerY = originY + diameter / 2f;

            float yConnection = TOP_PAD;
            float yBrand = yConnection + CONNECTION_HEIGHT + CONNECTION_GAP;
            float yTitle = yBrand + BRAND_HEIGHT + TITLE_TOP_GAP;
            float yMemory = yTitle + TITLE_HEIGHT + TITLE_BOTTOM_GAP;
            float yDown = yMemory + MEMORY_SIZE + DOWN_TOP_GAP;
            float yHint = yDown + DOWN_HEIGHT + HINT_TOP_GAP;
            float yFeedback = yHint + HINT_HEIGHT + FEEDBACK_TOP_GAP;

            float memoryRowWidth = MEMORY_SIZE * 3f + MEMORY_GAP * 2f;
            float memoryLeft = (100f - memoryRowWidth) / 2f;
            float downLeft = (100f - DOWN_WIDTH) / 2f;

            this.connection = box(originX, originY, unit, CONNECTION_LEFT, yConnection,
                    CONNECTION_RIGHT, yConnection + CONNECTION_HEIGHT);
            this.brand = box(originX, originY, unit, BRAND_LEFT, yBrand,
                    BRAND_RIGHT, yBrand + BRAND_HEIGHT);
            this.title = box(originX, originY, unit, TITLE_LEFT, yTitle,
                    TITLE_RIGHT, yTitle + TITLE_HEIGHT);
            this.memoryOne = box(originX, originY, unit, memoryLeft, yMemory,
                    memoryLeft + MEMORY_SIZE, yMemory + MEMORY_SIZE);
            this.memoryTwo = box(originX, originY, unit, memoryLeft + MEMORY_SIZE + MEMORY_GAP, yMemory,
                    memoryLeft + MEMORY_SIZE * 2f + MEMORY_GAP, yMemory + MEMORY_SIZE);
            this.memoryThree = box(originX, originY, unit, memoryLeft + (MEMORY_SIZE + MEMORY_GAP) * 2f, yMemory,
                    memoryLeft + memoryRowWidth, yMemory + MEMORY_SIZE);
            this.down = box(originX, originY, unit, downLeft, yDown,
                    downLeft + DOWN_WIDTH, yDown + DOWN_HEIGHT);
            this.hint = box(originX, originY, unit, HINT_LEFT, yHint,
                    HINT_RIGHT, yHint + HINT_HEIGHT);
            this.feedback = box(originX, originY, unit, FEEDBACK_LEFT, yFeedback,
                    FEEDBACK_RIGHT, yFeedback + FEEDBACK_HEIGHT);

            this.connectionText = CONNECTION_TEXT * unit;
            this.brandMark = BRAND_MARK * unit;
            this.brandGap = BRAND_GAP * unit;
            this.brandWord = BRAND_WORD_SIZE * unit;
            this.brandSub = BRAND_SUB_SIZE * unit;
            this.brandSubGap = BRAND_SUB_GAP * unit;
            this.titleText = TITLE_TEXT * unit;
            this.memoryText = MEMORY_TEXT * unit;
            this.memoryStroke = Math.max(1f, 0.28f * unit);
            this.memoryActiveStroke = Math.max(1.5f, 0.36f * unit);
            this.downText = DOWN_TEXT * unit;
            this.downIcon = DOWN_ICON * unit;
            this.downGap = DOWN_ICON_GAP * unit;
            this.downStroke = Math.max(1.5f, 0.38f * unit);
            this.downRadius = (DOWN_HEIGHT * unit) / 2f;
            this.hintText = HINT_TEXT * unit;
            this.feedbackText = FEEDBACK_TEXT * unit;
        }

        private static Box box(float originX, float originY, float unit,
                               float leftU, float topU, float rightU, float bottomU) {
            return new Box(
                    originX + leftU * unit,
                    originY + topU * unit,
                    originX + rightU * unit,
                    originY + bottomU * unit);
        }
    }

    public static Layout compute(int width, int height) {
        int safeWidth = Math.max(1, width);
        int safeHeight = Math.max(1, height);
        float diameter = Math.min(safeWidth, safeHeight);
        float unit = diameter / 100f;
        float originX = (safeWidth - diameter) / 2f;
        float originY = (safeHeight - diameter) / 2f;
        return new Layout(safeWidth, safeHeight, diameter, unit, originX, originY);
    }
}
