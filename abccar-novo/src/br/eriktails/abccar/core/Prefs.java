package br.eriktails.abccar.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Single access point for app preferences (file {@code abccar_prefs}).
 * Uses the same semantic keys and defaults as the original application.
 */
public final class Prefs {

    private static final String PREF_FILE = "abccar_prefs";

    private static final String KEY_DEVICE_ADDRESS = "bluetooth_device_address";
    private static final String KEY_DEVICE_IDENTIFIER = "device_identifier";
    private static final String KEY_CONTROL_TYPE = "isystem_control_type";
    private static final String KEY_FULL_LAYOUT = "control_full_layout";
    private static final String KEY_VIBRATE_ON_CLICK = "vibrate_on_button_click";
    private static final String KEY_KEEP_SCREEN_ON = "keep_screen_on";
    private static final String KEY_AUTO_ENABLED = "auto_adjust_enabled";
    private static final String KEY_PULSE_ENABLED = "pulse_enabled";
    private static final String KEY_BACKLIGHT_TIME = "backlight_time";
    private static final String KEY_LAST_MEMORY_SELECTED = "last_memory_selected";
    private static final String KEY_COLOR = "COLOR";
    private static final String KEY_RELAY_NOTIF_ASKED = "relay_notif_asked";

    private static final String SUFFIX_FRONT_LEFT = "front_left";
    private static final String SUFFIX_FRONT_RIGHT = "front_right";
    private static final String SUFFIX_BACK_LEFT = "back_left";
    private static final String SUFFIX_BACK_RIGHT = "back_right";

    private static final int DEFAULT_CONTROL_TYPE = -1;
    private static final int DEFAULT_BACKLIGHT_TIME = 10;
    private static final int DEFAULT_LAST_MEMORY = -1;
    private static final int DEFAULT_MEMORY_HEIGHT = 100;
    private static final int IDENTIFIER_LENGTH = 7;

    private static Prefs instance;

    private final SharedPreferences prefs;

    private Prefs(Context appContext) {
        this.prefs = appContext.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
    }

    /** Returns the cached instance bound to the application context. */
    public static synchronized Prefs get(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("context == null");
        }
        if (instance == null) {
            Context appContext = context.getApplicationContext();
            instance = new Prefs(appContext != null ? appContext : context);
        }
        return instance;
    }

    // ---------------------------------------------------------------- device

    public String getDeviceAddress() {
        return prefs.getString(KEY_DEVICE_ADDRESS, null);
    }

    public void setDeviceAddress(String address) {
        SharedPreferences.Editor editor = prefs.edit();
        if (address == null) {
            editor.remove(KEY_DEVICE_ADDRESS);
        } else {
            editor.putString(KEY_DEVICE_ADDRESS, address);
        }
        editor.apply();
    }

    /**
     * Loads the persisted 7-byte device identifier (Base64, NO_WRAP). If it is
     * absent or corrupt, generates a new one via {@link Protocol} and stores it.
     */
    public byte[] getDeviceIdentifier() {
        String stored = prefs.getString(KEY_DEVICE_IDENTIFIER, null);
        if (stored != null && !stored.isEmpty()) {
            try {
                byte[] decoded = Base64.decode(stored, Base64.NO_WRAP);
                if (decoded != null && decoded.length == IDENTIFIER_LENGTH) {
                    return decoded;
                }
            } catch (IllegalArgumentException ignored) {
                // Corrupt value: fall through and regenerate.
            }
        }
        byte[] generated = Protocol.newDeviceIdentifier();
        prefs.edit()
                .putString(KEY_DEVICE_IDENTIFIER, Base64.encodeToString(generated, Base64.NO_WRAP))
                .apply();
        return generated;
    }

    /** Returns the current 7-byte device identifier encoded as Base64 (NO_WRAP). */
    public String getDeviceIdentifierBase64() {
        return Base64.encodeToString(getDeviceIdentifier(), Base64.NO_WRAP);
    }

    /**
     * Replaces the persisted 7-byte device identifier. The module may only
     * accept commands carrying the identifier registered during its original
     * pairing, so importing it is required when reusing an already-paired module.
     */
    public void setDeviceIdentifier(byte[] identifier) {
        if (identifier == null || identifier.length != IDENTIFIER_LENGTH) {
            throw new IllegalArgumentException("Device identifier must be exactly "
                    + IDENTIFIER_LENGTH + " bytes");
        }
        prefs.edit()
                .putString(KEY_DEVICE_IDENTIFIER, Base64.encodeToString(identifier, Base64.NO_WRAP))
                .apply();
    }

    // ------------------------------------------------------------ connection

    /** Detected module control type; -1 when not yet synchronized. */
    public int getControlType() {
        return prefs.getInt(KEY_CONTROL_TYPE, DEFAULT_CONTROL_TYPE);
    }

    public void setControlType(int controlType) {
        prefs.edit().putInt(KEY_CONTROL_TYPE, controlType).apply();
    }

    public boolean isFullLayout() {
        return prefs.getBoolean(KEY_FULL_LAYOUT, true);
    }

    public void setFullLayout(boolean fullLayout) {
        prefs.edit().putBoolean(KEY_FULL_LAYOUT, fullLayout).apply();
    }

    // -------------------------------------------------------------- behavior

    public boolean isVibrateOnClick() {
        return prefs.getBoolean(KEY_VIBRATE_ON_CLICK, true);
    }

    public void setVibrateOnClick(boolean vibrate) {
        prefs.edit().putBoolean(KEY_VIBRATE_ON_CLICK, vibrate).apply();
    }

    public boolean isKeepScreenOn() {
        return prefs.getBoolean(KEY_KEEP_SCREEN_ON, true);
    }

    public boolean isRelayNotificationAsked() {
        return prefs.getBoolean(KEY_RELAY_NOTIF_ASKED, false);
    }

    public void setRelayNotificationAsked(boolean asked) {
        prefs.edit().putBoolean(KEY_RELAY_NOTIF_ASKED, asked).apply();
    }

    public void setKeepScreenOn(boolean keepScreenOn) {
        prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, keepScreenOn).apply();
    }

    public boolean isAutoEnabled() {
        return prefs.getBoolean(KEY_AUTO_ENABLED, false);
    }

    public void setAutoEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_ENABLED, enabled).apply();
    }

    public boolean isPulseEnabled() {
        return prefs.getBoolean(KEY_PULSE_ENABLED, false);
    }

    public void setPulseEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_PULSE_ENABLED, enabled).apply();
    }

    /** Backlight timeout in seconds; defaults to 10. */
    public int getBacklightTime() {
        return prefs.getInt(KEY_BACKLIGHT_TIME, DEFAULT_BACKLIGHT_TIME);
    }

    public void setBacklightTime(int seconds) {
        prefs.edit().putInt(KEY_BACKLIGHT_TIME, seconds).apply();
    }

    // ---------------------------------------------------------------- memory

    /** Last selected memory command wire value, or -1 when none is selected. */
    public int getLastMemorySelected() {
        return prefs.getInt(KEY_LAST_MEMORY_SELECTED, DEFAULT_LAST_MEMORY);
    }

    public void setLastMemorySelected(Integer commandValue) {
        int value = commandValue == null ? DEFAULT_LAST_MEMORY : commandValue.intValue();
        prefs.edit().putInt(KEY_LAST_MEMORY_SELECTED, value).apply();
    }

    /** True when this memory slot was saved at least once by ABC Car+. */
    public boolean hasMemoryHeights(Command cmd) {
        String prefix = memorySlotPrefix(cmd);
        return prefs.contains(prefix + SUFFIX_FRONT_LEFT)
                && prefs.contains(prefix + SUFFIX_FRONT_RIGHT)
                && prefs.contains(prefix + SUFFIX_BACK_LEFT)
                && prefs.contains(prefix + SUFFIX_BACK_RIGHT);
    }

    /**
     * Saves the four memory heights. The parameter order is
     * (leftFront, rightFront, leftBack, rightBack). Accepts either the
     * recall commands (MEMORY_ONE/TWO/THREE) or the save commands
     * (SAVE_MEMORY_ONE/TWO/THREE) as slot identifiers; both map to the same
     * slot. Any other command throws {@link IllegalArgumentException}.
     */
    public void saveMemoryHeights(Command cmd, int leftFront, int rightFront, int leftBack, int rightBack) {
        String prefix = memorySlotPrefix(cmd);
        prefs.edit()
                .putString(prefix + SUFFIX_FRONT_LEFT, String.valueOf(leftFront))
                .putString(prefix + SUFFIX_FRONT_RIGHT, String.valueOf(rightFront))
                .putString(prefix + SUFFIX_BACK_LEFT, String.valueOf(leftBack))
                .putString(prefix + SUFFIX_BACK_RIGHT, String.valueOf(rightBack))
                .apply();
    }

    /**
     * Returns {leftFront, rightFront, leftBack, rightBack} for the given
     * memory slot, defaulting each value to 100. Accepts MEMORY_ONE/TWO/THREE
     * or SAVE_MEMORY_ONE/TWO/THREE; any other command throws
     * {@link IllegalArgumentException}.
     */
    public int[] getMemoryHeights(Command cmd) {
        String prefix = memorySlotPrefix(cmd);
        return new int[]{
                readIntString(prefix + SUFFIX_FRONT_LEFT, DEFAULT_MEMORY_HEIGHT),
                readIntString(prefix + SUFFIX_FRONT_RIGHT, DEFAULT_MEMORY_HEIGHT),
                readIntString(prefix + SUFFIX_BACK_LEFT, DEFAULT_MEMORY_HEIGHT),
                readIntString(prefix + SUFFIX_BACK_RIGHT, DEFAULT_MEMORY_HEIGHT)
        };
    }

    private static String memorySlotPrefix(Command cmd) {
        if (cmd == null) {
            throw new IllegalArgumentException("cmd == null");
        }
        switch (cmd) {
            case MEMORY_ONE:
            case SAVE_MEMORY_ONE:
                return Command.SAVE_MEMORY_ONE.name();
            case MEMORY_TWO:
            case SAVE_MEMORY_TWO:
                return Command.SAVE_MEMORY_TWO.name();
            case MEMORY_THREE:
            case SAVE_MEMORY_THREE:
                return Command.SAVE_MEMORY_THREE.name();
            default:
                throw new IllegalArgumentException("Not a memory command: " + cmd);
        }
    }

    private int readIntString(String key, int defaultValue) {
        String raw = prefs.getString(key, null);
        if (raw == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    // ---------------------------------------------------------------- colors

    /** Color for the given target; defaults to BLACK. */
    public ColorLight.Colors getColor(ColorLight.Command cmd) {
        if (cmd == null) {
            return ColorLight.Colors.BLACK;
        }
        ColorLight.Colors color = readColors().get(cmd);
        return color != null ? color : ColorLight.Colors.BLACK;
    }

    /** Persists the color for the given target, keeping the other target intact. */
    public void setColor(ColorLight.Command cmd, ColorLight.Colors color) {
        if (cmd == null) {
            throw new IllegalArgumentException("cmd == null");
        }
        ColorLight.Colors value = color != null ? color : ColorLight.Colors.BLACK;
        Map<ColorLight.Command, ColorLight.Colors> colors = new LinkedHashMap<>();
        colors.put(ColorLight.Command.BACKLIGHT, getColor(ColorLight.Command.BACKLIGHT));
        colors.put(ColorLight.Command.SPECIAL, getColor(ColorLight.Command.SPECIAL));
        colors.put(cmd, value);
        prefs.edit()
                .putString(KEY_COLOR, ColorLight.toString(colors))
                .apply();
    }

    private Map<ColorLight.Command, ColorLight.Colors> readColors() {
        String serialized = prefs.getString(KEY_COLOR, null);
        if (serialized == null) {
            Map<ColorLight.Command, ColorLight.Colors> defaults = new LinkedHashMap<>();
            defaults.put(ColorLight.Command.BACKLIGHT, ColorLight.Colors.BLACK);
            defaults.put(ColorLight.Command.SPECIAL, ColorLight.Colors.BLACK);
            return defaults;
        }
        return ColorLight.fromString(serialized);
    }

    // ---------------------------------------------------------------- backup

    private static final String BACKUP_HEADER = "ABCCARPLUS-BACKUP-1";
    private static final String BACKUP_END = "END";

    /** Result of importing a settings backup. */
    public static final class ImportResult {
        public final boolean ok;
        public final String message;

        ImportResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    /**
     * Serializes connection/settings/preferences into a plain-text backup block.
     * The block includes the 7-byte pairing identifier, so treat it as private.
     */
    public String exportBackup() {
        StringBuilder sb = new StringBuilder();
        sb.append(BACKUP_HEADER).append('\n');
        sb.append("address=").append(nullToEmpty(getDeviceAddress())).append('\n');
        sb.append("identifier=").append(getDeviceIdentifierBase64()).append('\n');
        sb.append("control_type=").append(getControlType()).append('\n');
        sb.append("full_layout=").append(isFullLayout()).append('\n');
        sb.append("vibrate=").append(isVibrateOnClick()).append('\n');
        sb.append("keep_screen_on=").append(isKeepScreenOn()).append('\n');
        sb.append("auto=").append(isAutoEnabled()).append('\n');
        sb.append("pulse=").append(isPulseEnabled()).append('\n');
        sb.append("backlight=").append(getBacklightTime()).append('\n');
        sb.append("last_memory=").append(getLastMemorySelected()).append('\n');
        sb.append("color=").append(ColorLight.toString(readColors())).append('\n');
        Command[] slots = {Command.SAVE_MEMORY_ONE, Command.SAVE_MEMORY_TWO, Command.SAVE_MEMORY_THREE};
        for (int i = 0; i < slots.length; i++) {
            sb.append("memory_").append(i + 1).append('=');
            if (hasMemoryHeights(slots[i])) {
                int[] h = getMemoryHeights(slots[i]);
                sb.append(h[0]).append(',').append(h[1]).append(',')
                        .append(h[2]).append(',').append(h[3]);
            }
            sb.append('\n');
        }
        sb.append(BACKUP_END);
        return sb.toString();
    }

    /**
     * Validates and applies a backup block produced by {@link #exportBackup()}.
     * Invalid or out-of-range fields reject the whole import without changing
     * the current preferences.
     */
    public ImportResult importBackup(String text) {
        if (text == null || text.trim().isEmpty()) {
            return new ImportResult(false, "Texto de backup vazio.");
        }
        String[] lines = text.replace("\r", "").split("\n");
        Map<String, String> values = new LinkedHashMap<>();
        boolean headerFound = false;
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            if (!headerFound) {
                if (BACKUP_HEADER.equals(line)) {
                    headerFound = true;
                    continue;
                }
                return new ImportResult(false, "Cabeçalho de backup não reconhecido.");
            }
            if (BACKUP_END.equals(line)) break;
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            values.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
        }
        if (!headerFound) {
            return new ImportResult(false, "Cabeçalho de backup não encontrado.");
        }

        String address = null;
        boolean hasAddress = values.containsKey("address");
        if (hasAddress) {
            String raw = values.get("address");
            if (!raw.isEmpty()) {
                if (!raw.matches("(?i)[0-9a-f]{2}(:[0-9a-f]{2}){5}")) {
                    return new ImportResult(false, "Endereço do controle inválido.");
                }
                address = raw.toUpperCase(java.util.Locale.US);
            }
        }

        byte[] identifier = null;
        if (values.containsKey("identifier") && !values.get("identifier").isEmpty()) {
            identifier = decodeIdentifier(values.get("identifier"));
            if (identifier == null) {
                return new ImportResult(false, "Identificador do controle inválido.");
            }
        }

        Integer controlType = null;
        if (values.containsKey("control_type")) {
            try {
                int type = Integer.parseInt(values.get("control_type"));
                if (type < -1 || type > 4) {
                    return new ImportResult(false, "Tipo de controle fora da faixa -1–4.");
                }
                controlType = type;
            } catch (NumberFormatException e) {
                return new ImportResult(false, "Tipo de controle inválido.");
            }
        }

        Boolean fullLayout = parseBoolean(values, "full_layout");
        Boolean vibrate = parseBoolean(values, "vibrate");
        Boolean keepScreenOn = parseBoolean(values, "keep_screen_on");
        Boolean auto = parseBoolean(values, "auto");
        Boolean pulse = parseBoolean(values, "pulse");

        Integer backlight = null;
        if (values.containsKey("backlight")) {
            try {
                int seconds = Integer.parseInt(values.get("backlight"));
                if (seconds != 10 && seconds != 30 && seconds != 60 && seconds != 120 && seconds != 300) {
                    return new ImportResult(false, "Tempo de luz de fundo inválido.");
                }
                backlight = seconds;
            } catch (NumberFormatException e) {
                return new ImportResult(false, "Tempo de luz de fundo inválido.");
            }
        }

        Integer lastMemory = null;
        if (values.containsKey("last_memory")) {
            try {
                lastMemory = Integer.parseInt(values.get("last_memory"));
            } catch (NumberFormatException e) {
                return new ImportResult(false, "Memória selecionada inválida.");
            }
        }

        String color = null;
        boolean hasColor = values.containsKey("color");
        if (hasColor) {
            color = values.get("color");
            if (!color.isEmpty()) {
                if (color.length() > 120 || color.contains("/") && color.split("/").length > 8) {
                    return new ImportResult(false, "Cores inválidas no backup.");
                }
                // Valida formato básico; valores desconhecidos são ignorados pelo parser tolerante.
                ColorLight.fromString(color);
            }
        }

        Command[] slots = {Command.SAVE_MEMORY_ONE, Command.SAVE_MEMORY_TWO, Command.SAVE_MEMORY_THREE};
        int[][] memories = new int[3][];
        boolean[] memoryProvided = new boolean[3];
        for (int i = 0; i < slots.length; i++) {
            String key = "memory_" + (i + 1);
            if (!values.containsKey(key)) continue;
            memoryProvided[i] = true;
            String raw = values.get(key);
            if (raw.isEmpty()) {
                continue;
            }
            String[] parts = raw.split(",");
            if (parts.length != 4) {
                return new ImportResult(false, "Memória " + (i + 1) + " inválida.");
            }
            int[] h = new int[4];
            for (int j = 0; j < 4; j++) {
                try {
                    h[j] = Integer.parseInt(parts[j].trim());
                } catch (NumberFormatException e) {
                    return new ImportResult(false, "Memória " + (i + 1) + " inválida.");
                }
                if (h[j] < 0 || h[j] > 100) {
                    return new ImportResult(false, "Altura fora da faixa 0–100 na memória " + (i + 1) + ".");
                }
            }
            memories[i] = h;
        }

        SharedPreferences.Editor editor = prefs.edit();
        if (hasAddress) {
            if (address == null) editor.remove(KEY_DEVICE_ADDRESS);
            else editor.putString(KEY_DEVICE_ADDRESS, address);
        }
        if (identifier != null) {
            editor.putString(KEY_DEVICE_IDENTIFIER, Base64.encodeToString(identifier, Base64.NO_WRAP));
        }
        if (controlType != null) editor.putInt(KEY_CONTROL_TYPE, controlType);
        if (fullLayout != null) editor.putBoolean(KEY_FULL_LAYOUT, fullLayout);
        if (vibrate != null) editor.putBoolean(KEY_VIBRATE_ON_CLICK, vibrate);
        if (keepScreenOn != null) editor.putBoolean(KEY_KEEP_SCREEN_ON, keepScreenOn);
        if (auto != null) editor.putBoolean(KEY_AUTO_ENABLED, auto);
        if (pulse != null) editor.putBoolean(KEY_PULSE_ENABLED, pulse);
        if (backlight != null) editor.putInt(KEY_BACKLIGHT_TIME, backlight);
        if (lastMemory != null) editor.putInt(KEY_LAST_MEMORY_SELECTED, lastMemory);
        if (hasColor) {
            if (color == null || color.isEmpty()) editor.remove(KEY_COLOR);
            else editor.putString(KEY_COLOR, color);
        }
        for (int i = 0; i < slots.length; i++) {
            if (!memoryProvided[i]) continue;
            String prefix = memorySlotPrefix(slots[i]);
            if (memories[i] == null) {
                editor.remove(prefix + SUFFIX_FRONT_LEFT)
                        .remove(prefix + SUFFIX_FRONT_RIGHT)
                        .remove(prefix + SUFFIX_BACK_LEFT)
                        .remove(prefix + SUFFIX_BACK_RIGHT);
            } else {
                int[] h = memories[i];
                editor.putString(prefix + SUFFIX_FRONT_LEFT, String.valueOf(h[0]))
                        .putString(prefix + SUFFIX_FRONT_RIGHT, String.valueOf(h[1]))
                        .putString(prefix + SUFFIX_BACK_LEFT, String.valueOf(h[2]))
                        .putString(prefix + SUFFIX_BACK_RIGHT, String.valueOf(h[3]));
            }
        }
        editor.apply();
        return new ImportResult(true, "Configurações importadas.");
    }

    private static Boolean parseBoolean(Map<String, String> values, String key) {
        if (!values.containsKey(key)) return null;
        String raw = values.get(key).trim();
        if ("true".equalsIgnoreCase(raw)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(raw)) return Boolean.FALSE;
        return null;
    }

    private static byte[] decodeIdentifier(String raw) {
        String normalized = raw == null ? "" : raw.replaceAll("\\s+", "");
        if (normalized.isEmpty()) return null;
        while (normalized.length() % 4 != 0) {
            normalized = normalized + "=";
        }
        for (int flags : new int[]{Base64.DEFAULT, Base64.URL_SAFE}) {
            try {
                byte[] decoded = Base64.decode(normalized, flags);
                if (decoded != null && decoded.length == IDENTIFIER_LENGTH) {
                    return decoded;
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        return null;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
