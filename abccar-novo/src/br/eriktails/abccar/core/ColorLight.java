package br.eriktails.abccar.core;

import java.util.HashMap;
import java.util.Map;

/**
 * A selected light color target (backlight or special commands) and its color.
 * Pure Java: contains no Android dependencies.
 */
public final class ColorLight {

    /** Which light the color applies to. */
    public enum Command {
        BACKLIGHT("Backlight"),
        SPECIAL("Comandos especiais");

        public final String value;

        Command(String value) {
            this.value = value;
        }

        /** Returns the command matching the stored label, or {@code null}. */
        public static Command fromValue(String value) {
            if (value == null) {
                return null;
            }
            for (Command command : values()) {
                if (command.value.equals(value)) {
                    return command;
                }
            }
            return null;
        }
    }

    /** Available colors, with persisted values and approximate Material UI colors. */
    public enum Colors {
        RED(0, 0xFFF44336),
        GREEN(1, 0xFF4CAF50),
        BLUE(2, 0xFF2196F3),
        YELLOW(3, 0xFFFFEB3B),
        MAGENTA(4, 0xFFE040FB),
        CYAN(5, 0xFF00BCD4),
        WHITE(6, 0xFFFFFFFF),
        BLACK(7, 0xFF212121);

        private final int value;
        private final int uiColor;

        Colors(int value, int uiColor) {
            this.value = value;
            this.uiColor = uiColor;
        }

        public int value() {
            return value;
        }

        /** ARGB color suitable for UI rendering. */
        public int uiColor() {
            return uiColor;
        }

        /** Returns the color for the persisted value, or {@code null} if unknown. */
        public static Colors fromInt(int value) {
            for (Colors color : values()) {
                if (color.value == value) {
                    return color;
                }
            }
            return null;
        }
    }

    private final Command command;
    private final Colors color;

    public ColorLight(Command command, Colors color) {
        this.command = command;
        this.color = color;
    }

    public Command getCommand() {
        return command;
    }

    public Colors getColor() {
        return color;
    }

    /**
     * Maps a decoded system color command ({@code COLOR_*}) to a {@link Colors}
     * value; anything unknown or not a color command defaults to BLACK.
     */
    public static Colors fromSystemColor(br.eriktails.abccar.core.Command command) {
        if (command == null) {
            return Colors.BLACK;
        }
        switch (command) {
            case COLOR_RED:
                return Colors.RED;
            case COLOR_GREEN:
                return Colors.GREEN;
            case COLOR_BLUE:
                return Colors.BLUE;
            case COLOR_YELLOW:
                return Colors.YELLOW;
            case COLOR_MAGENTA:
                return Colors.MAGENTA;
            case COLOR_CYAN:
                return Colors.CYAN;
            case COLOR_WHITE:
                return Colors.WHITE;
            case COLOR_BLACK:
                return Colors.BLACK;
            default:
                return Colors.BLACK;
        }
    }

    /**
     * Serializes the color selection using the original persisted format:
     * {@code <command label>-<color value>} entries joined by {@code "/"}.
     * Null keys/values are skipped; an empty or null map yields {@code ""}.
     */
    public static String toString(Map<Command, Colors> colors) {
        if (colors == null || colors.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Command, Colors> entry : colors.entrySet()) {
            Command command = entry.getKey();
            Colors color = entry.getValue();
            if (command == null || color == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('/');
            }
            sb.append(command.value).append('-').append(color.value());
        }
        return sb.toString();
    }

    /**
     * Parses a serialized color selection. Tolerant of null/empty input,
     * malformed entries and unknown commands or colors: those are skipped.
     * Never returns {@code null}.
     */
    public static Map<Command, Colors> fromString(String serialized) {
        Map<Command, Colors> result = new HashMap<>();
        if (serialized == null || serialized.isEmpty()) {
            return result;
        }
        String[] entries = serialized.split("/");
        for (String entry : entries) {
            if (entry.isEmpty()) {
                continue;
            }
            int separator = entry.indexOf('-');
            if (separator <= 0 || separator == entry.length() - 1) {
                continue;
            }
            String commandLabel = entry.substring(0, separator).trim();
            String colorValue = entry.substring(separator + 1).trim();
            Command command = Command.fromValue(commandLabel);
            if (command == null) {
                continue;
            }
            int parsedColor;
            try {
                parsedColor = Integer.parseInt(colorValue);
            } catch (NumberFormatException ignored) {
                continue;
            }
            Colors color = Colors.fromInt(parsedColor);
            if (color != null) {
                result.put(command, color);
            }
        }
        return result;
    }
}
