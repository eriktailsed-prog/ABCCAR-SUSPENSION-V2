package br.eriktails.abccar.core;

import java.security.SecureRandom;
import java.util.UUID;

/**
 * Pure-Java protocol encoding/decoding for the BLE remote-control module.
 * No Android dependencies, so every frame can be unit-tested on the JVM.
 */
public final class Protocol {

    public static final UUID SERVICE_UUID =
            UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB");
    public static final UUID CHARACTERISTIC_UUID =
            UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB");
    public static final UUID CCCD_UUID =
            UUID.fromString("00002902-0000-1000-8000-00805F9B34FB");

    private static final int ID_LENGTH = 7;
    private static final int COMMAND_FRAME_LENGTH = 8;
    private static final int COLOR_FRAME_LENGTH = 9;
    private static final int MEMORY_FRAME_LENGTH = 12;
    private static final int STATUS_FRAME_LENGTH = 7;

    private static final SecureRandom RANDOM = new SecureRandom();

    private Protocol() {
    }

    /** Generates a fresh 7-byte device identifier. */
    public static byte[] newDeviceIdentifier() {
        byte[] id = new byte[ID_LENGTH];
        RANDOM.nextBytes(id);
        return id;
    }

    /** Basic command frame: 7-byte id prefix + command byte. */
    public static byte[] commandFrame(byte[] id, Command cmd) {
        requireId(id);
        if (cmd == null) {
            throw new IllegalArgumentException("cmd == null");
        }
        byte[] frame = new byte[COMMAND_FRAME_LENGTH];
        System.arraycopy(id, 0, frame, 0, ID_LENGTH);
        frame[7] = cmd.value();
        return frame;
    }

    /** Feature query frame: 7-byte id prefix + GET_FEATURES byte. */
    public static byte[] featureQueryFrame(byte[] id) {
        requireId(id);
        byte[] frame = new byte[COMMAND_FRAME_LENGTH];
        System.arraycopy(id, 0, frame, 0, ID_LENGTH);
        frame[7] = Command.GET_FEATURES.value();
        return frame;
    }

    /**
     * Color configuration frame: 7-byte id prefix, color target byte
     * (memory/special or backlight), and color byte.
     */
    public static byte[] colorFrame(byte[] id, ColorLight colorLight) {
        requireId(id);
        if (colorLight == null) {
            throw new IllegalArgumentException("colorLight == null");
        }
        ColorLight.Command target = colorLight.getCommand();
        ColorLight.Colors color = colorLight.getColor();
        if (target == null) {
            throw new IllegalArgumentException("colorLight.command == null");
        }
        if (color == null) {
            throw new IllegalArgumentException("colorLight.color == null");
        }

        byte[] frame = new byte[COLOR_FRAME_LENGTH];
        System.arraycopy(id, 0, frame, 0, ID_LENGTH);

        switch (target) {
            case SPECIAL:
                frame[7] = Command.DEFINE_MEMORY_COLOR.value();
                break;
            case BACKLIGHT:
                frame[7] = Command.DEFINE_BACKLIGHT_COLOR.value();
                break;
            default:
                throw new IllegalArgumentException("Unsupported color target: " + target);
        }

        switch (color) {
            case RED:
                frame[8] = Command.COLOR_RED.value();
                break;
            case GREEN:
                frame[8] = Command.COLOR_GREEN.value();
                break;
            case BLUE:
                frame[8] = Command.COLOR_BLUE.value();
                break;
            case YELLOW:
                frame[8] = Command.COLOR_YELLOW.value();
                break;
            case MAGENTA:
                frame[8] = Command.COLOR_MAGENTA.value();
                break;
            case CYAN:
                frame[8] = Command.COLOR_CYAN.value();
                break;
            case WHITE:
                frame[8] = Command.COLOR_WHITE.value();
                break;
            case BLACK:
                frame[8] = Command.COLOR_BLACK.value();
                break;
            default:
                throw new IllegalArgumentException("Unsupported color: " + color);
        }
        return frame;
    }

    /**
     * Memory save/test frame (12 bytes): 7-byte id prefix, the memory/test
     * command byte, then left-back, right-back, left-front, right-front.
     * Accepts SAVE_MEMORY_ONE/TWO/THREE and TEST_MEMORY only.
     */
    public static byte[] memoryFrame(byte[] id, Command memoryOrTestCmd,
                                     int leftBack, int rightBack,
                                     int leftFront, int rightFront) {
        requireId(id);
        if (memoryOrTestCmd == null) {
            throw new IllegalArgumentException("cmd == null");
        }
        switch (memoryOrTestCmd) {
            case SAVE_MEMORY_ONE:
            case SAVE_MEMORY_TWO:
            case SAVE_MEMORY_THREE:
            case TEST_MEMORY:
                break;
            default:
                throw new IllegalArgumentException("Not a memory/test command: " + memoryOrTestCmd);
        }
        byte[] frame = new byte[MEMORY_FRAME_LENGTH];
        System.arraycopy(id, 0, frame, 0, ID_LENGTH);
        frame[7] = memoryOrTestCmd.value();
        frame[8] = (byte) leftBack;
        frame[9] = (byte) rightBack;
        frame[10] = (byte) leftFront;
        frame[11] = (byte) rightFront;
        return frame;
    }

    /**
     * Parses a 7-byte status notification. Returns {@code null} when the
     * frame is null, has the wrong length, or lacks the expected start/finish
     * marker bytes.
     *
     * <p>Fields: 1 = backlight color command, 2 = special color command,
     * 3 = backlight time command, 4 = auto-adjust command, 5 = selected
     * command. Unknown or non-color values in fields 1/2 leave the
     * corresponding color {@code null}; an unknown field leaves its value
     * {@code null}.</p>
     */
    public static Status parseStatus(byte[] data) {
        if (data == null || data.length != STATUS_FRAME_LENGTH) {
            return null;
        }
        if (data[0] != Command.UPDATE_START.value()
                || data[6] != Command.UPDATE_FINISH.value()) {
            return null;
        }

        ColorLight.Colors backlightColor = parseColor(data[1]);
        ColorLight.Colors specialColor = parseColor(data[2]);

        Command backlightCommand = Command.fromValue(data[3]);
        Integer backlightSeconds = backlightCommand != null
                ? Integer.valueOf(backlightCommand.backlightSeconds())
                : null;

        Command autoCommand = Command.fromValue(data[4]);
        Boolean autoEnabled = autoCommand != null
                ? Boolean.valueOf(autoCommand == Command.AUTO_ADJUST_ON)
                : null;

        Command selected = Command.fromValue(data[5]);
        boolean fullDown = selected == Command.FULL_DOWN;

        return new Status(backlightColor, specialColor, backlightSeconds, autoEnabled, selected, fullDown);
    }

    private static ColorLight.Colors parseColor(byte raw) {
        Command command = Command.fromValue(raw);
        if (command == null || !isColorCommand(command)) {
            return null;
        }
        return ColorLight.fromSystemColor(command);
    }

    private static boolean isColorCommand(Command command) {
        switch (command) {
            case COLOR_RED:
            case COLOR_GREEN:
            case COLOR_BLUE:
            case COLOR_YELLOW:
            case COLOR_MAGENTA:
            case COLOR_CYAN:
            case COLOR_WHITE:
            case COLOR_BLACK:
                return true;
            default:
                return false;
        }
    }

    private static void requireId(byte[] id) {
        if (id == null) {
            throw new IllegalArgumentException("id == null");
        }
        if (id.length != ID_LENGTH) {
            throw new IllegalArgumentException("Device identifier must be exactly " + ID_LENGTH + " bytes");
        }
    }
}
