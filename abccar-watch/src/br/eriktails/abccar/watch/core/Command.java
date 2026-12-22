package br.eriktails.abccar.watch.core;

/**
 * Every command understood by the remote-control BLE module.
 *
 * <p>Declaration order and wire values mirror the original application's
 * command enum so ordinal-based behaviour and the protocol remain compatible.</p>
 */
public enum Command {
    WAKE_UP((byte) -73),
    FRONT_UP((byte) -3),
    FRONT_DOWN((byte) -6),
    FRONT_LEFT_UP((byte) -2),
    FRONT_LEFT_DOWN((byte) -5),
    FRONT_RIGHT_UP((byte) -4),
    FRONT_RIGHT_DOWN((byte) -7),
    BACK_UP((byte) -9),
    BACK_DOWN((byte) -12),
    BACK_LEFT_UP((byte) -8),
    BACK_LEFT_DOWN((byte) -11),
    BACK_RIGHT_UP((byte) -10),
    BACK_RIGHT_DOWN((byte) -13),
    FRONT_UP_PULSE((byte) -26),
    FRONT_DOWN_PULSE((byte) -27),
    FRONT_LEFT_UP_PULSE((byte) -30),
    FRONT_LEFT_DOWN_PULSE((byte) -31),
    FRONT_RIGHT_UP_PULSE((byte) -28),
    FRONT_RIGHT_DOWN_PULSE((byte) -29),
    BACK_UP_PULSE((byte) -32),
    BACK_DOWN_PULSE((byte) -33),
    BACK_LEFT_UP_PULSE((byte) -36),
    BACK_LEFT_DOWN_PULSE((byte) -37),
    BACK_RIGHT_UP_PULSE((byte) -34),
    BACK_RIGHT_DOWN_PULSE((byte) -35),
    MEMORY_ONE((byte) -17),
    MEMORY_TWO((byte) -18),
    MEMORY_THREE((byte) -19),
    SAVE_MEMORY_ONE((byte) -50),
    SAVE_MEMORY_TWO((byte) -51),
    SAVE_MEMORY_THREE((byte) -52),
    TEST_MEMORY((byte) -49),
    FULL_DOWN((byte) -15),
    AUTO_ADJUST_ON((byte) -14),
    AUTO_ADJUST_OFF((byte) -22),
    SYNCHRONIZE((byte) -20),
    SYNCHRONIZE_ACCEPT((byte) 66),
    SYNCHRONIZE_SUCCESS((byte) 67),
    CALIBRATE((byte) -21),
    RESET_VALVES((byte) -48),
    GET_FEATURES((byte) -23),
    SENSOR_INSTALLED((byte) 65),
    COLOR_INSTALLED((byte) 64),
    GET_FEATURES_STOP((byte) 62),
    COLOR_RED((byte) 6),
    COLOR_GREEN((byte) 5),
    COLOR_BLUE((byte) 3),
    COLOR_YELLOW((byte) 4),
    COLOR_MAGENTA((byte) 2),
    COLOR_CYAN((byte) 1),
    COLOR_WHITE((byte) 0),
    COLOR_BLACK((byte) 7),
    DEFINE_BACKLIGHT_COLOR((byte) -70),
    DEFINE_MEMORY_COLOR((byte) -71),
    BACKLIGHT_10((byte) -65),
    BACKLIGHT_30((byte) -66),
    BACKLIGHT_60((byte) -67),
    BACKLIGHT_120((byte) -68),
    BACKLIGHT_300((byte) -69),
    UPDATE_START((byte) 63),
    UPDATE_FINISH((byte) 60),
    NO_MEMORY_SELECTED((byte) -96);

    private final byte value;

    Command(byte value) {
        this.value = value;
    }

    /** Raw wire byte for this command. */
    public byte value() {
        return value;
    }

    /** Returns the command for the given wire byte, or {@code null} if unknown. */
    public static Command fromValue(byte value) {
        for (Command command : values()) {
            if (command.value == value) {
                return command;
            }
        }
        return null;
    }

    /** True for the three recall-memory commands (MEMORY_ONE/TWO/THREE). */
    public boolean isMemoryCommand() {
        return this == MEMORY_ONE || this == MEMORY_TWO || this == MEMORY_THREE;
    }

    /** True for directional movement commands, FULL_DOWN and CALIBRATE. */
    public boolean isPositionCommand() {
        switch (this) {
            case FRONT_UP:
            case FRONT_DOWN:
            case FRONT_LEFT_UP:
            case FRONT_LEFT_DOWN:
            case FRONT_RIGHT_UP:
            case FRONT_RIGHT_DOWN:
            case BACK_UP:
            case BACK_DOWN:
            case BACK_LEFT_UP:
            case BACK_LEFT_DOWN:
            case BACK_RIGHT_UP:
            case BACK_RIGHT_DOWN:
            case FULL_DOWN:
            case CALIBRATE:
                return true;
            default:
                return false;
        }
    }

    /**
     * Returns the matching pulse variant for the 12 directional movement
     * commands; every other command returns itself.
     */
    public Command pulseVariant() {
        switch (this) {
            case FRONT_UP:
                return FRONT_UP_PULSE;
            case FRONT_DOWN:
                return FRONT_DOWN_PULSE;
            case FRONT_LEFT_UP:
                return FRONT_LEFT_UP_PULSE;
            case FRONT_LEFT_DOWN:
                return FRONT_LEFT_DOWN_PULSE;
            case FRONT_RIGHT_UP:
                return FRONT_RIGHT_UP_PULSE;
            case FRONT_RIGHT_DOWN:
                return FRONT_RIGHT_DOWN_PULSE;
            case BACK_UP:
                return BACK_UP_PULSE;
            case BACK_DOWN:
                return BACK_DOWN_PULSE;
            case BACK_LEFT_UP:
                return BACK_LEFT_UP_PULSE;
            case BACK_LEFT_DOWN:
                return BACK_LEFT_DOWN_PULSE;
            case BACK_RIGHT_UP:
                return BACK_RIGHT_UP_PULSE;
            case BACK_RIGHT_DOWN:
                return BACK_RIGHT_DOWN_PULSE;
            default:
                return this;
        }
    }

    /** Backlight duration encoded by this command; 10 seconds for anything else. */
    public int backlightSeconds() {
        switch (this) {
            case BACKLIGHT_30:
                return 30;
            case BACKLIGHT_60:
                return 60;
            case BACKLIGHT_120:
                return 120;
            case BACKLIGHT_300:
                return 300;
            default:
                return 10;
        }
    }

    /** True when this command targets the "special commands" color slot. */
    public boolean specialColorTarget() {
        switch (this) {
            case MEMORY_ONE:
            case MEMORY_TWO:
            case MEMORY_THREE:
            case FULL_DOWN:
                return true;
            default:
                return false;
        }
    }
}
