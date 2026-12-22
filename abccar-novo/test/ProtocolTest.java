import br.eriktails.abccar.core.ColorLight;
import br.eriktails.abccar.core.Command;
import br.eriktails.abccar.core.FullDownAction;
import br.eriktails.abccar.core.Protocol;
import br.eriktails.abccar.core.Status;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain-JVM tests for the core protocol module (no JUnit, no Android).
 * Run with: java ProtocolTest
 */
public class ProtocolTest {

    private static int checks = 0;

    public static void main(String[] args) {
        testUuidConstants();
        testDeviceIdentifier();
        testCommandValuesAndLookup();
        testCommandHelpers();
        testCommandFrame();
        testFeatureQueryFrame();
        testColorFrame();
        testMemoryFrame();
        testStatusParsing();
        testPulseVariants();
        testFullDownAction();
        testBacklightSeconds();
        testColorLightSerialization();
        testColorLightFromSystemColor();
        testColorsEnum();
        testInvalidArguments();
        // Sanity: make sure at least the core assertion groups ran.
        if (checks == 0) {
            throw new AssertionError("No assertions executed");
        }
        System.out.println("PROTOCOL_TESTS_OK");
    }

    // ------------------------------------------------------------- helpers

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void checkEquals(Object expected, Object actual, String message) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + " expected=" + expected + " actual=" + actual);
        }
    }

    private static void checkBytesEqual(byte[] expected, byte[] actual, String message) {
        checks++;
        if (!Arrays.equals(expected, actual)) {
            throw new AssertionError(message + " expected length=" + expected.length
                    + " actual length=" + actual.length);
        }
    }

    private static void expectIllegalArgument(Runnable action, String message) {
        checks++;
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException: " + message);
    }

    private static byte[] sampleId() {
        return new byte[]{0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77};
    }

    private static byte[] statusFrame(byte f1, byte f2, byte f3, byte f4, byte f5) {
        return new byte[]{
                Command.UPDATE_START.value(),
                f1, f2, f3, f4, f5,
                Command.UPDATE_FINISH.value()
        };
    }

    // --------------------------------------------------------------- tests

    private static void testUuidConstants() {
        checkEquals("0000ffe0-0000-1000-8000-00805f9b34fb", Protocol.SERVICE_UUID.toString().toLowerCase(),
                "SERVICE_UUID must match the original service UUID");
        checkEquals("0000ffe1-0000-1000-8000-00805f9b34fb", Protocol.CHARACTERISTIC_UUID.toString().toLowerCase(),
                "CHARACTERISTIC_UUID must match the original characteristic UUID");
        checkEquals("00002902-0000-1000-8000-00805f9b34fb", Protocol.CCCD_UUID.toString().toLowerCase(),
                "CCCD_UUID must match the CCCD descriptor UUID");
    }

    private static void testDeviceIdentifier() {
        byte[] first = Protocol.newDeviceIdentifier();
        checkEquals(7, first.length, "identifier must be 7 bytes");
        byte[] second = Protocol.newDeviceIdentifier();
        checkEquals(7, second.length, "identifier must be 7 bytes");
        check(!Arrays.equals(first, second), "two random identifiers should differ");
        byte[] firstCopy = first.clone();
        Protocol.commandFrame(first, Command.WAKE_UP);
        checkBytesEqual(firstCopy, first, "building a frame must not mutate the id array");
    }

    private static void testCommandValuesAndLookup() {
        // Wire values explicitly asserted for protocol compatibility.
        checkEquals((byte) -73, Command.WAKE_UP.value(), "WAKE_UP value");
        checkEquals((byte) -3, Command.FRONT_UP.value(), "FRONT_UP value");
        checkEquals((byte) -7, Command.FRONT_RIGHT_DOWN.value(), "FRONT_RIGHT_DOWN value");
        checkEquals((byte) -13, Command.BACK_RIGHT_DOWN.value(), "BACK_RIGHT_DOWN value");
        checkEquals((byte) -26, Command.FRONT_UP_PULSE.value(), "FRONT_UP_PULSE value");
        checkEquals((byte) -35, Command.BACK_RIGHT_DOWN_PULSE.value(), "BACK_RIGHT_DOWN_PULSE value");
        checkEquals((byte) -17, Command.MEMORY_ONE.value(), "MEMORY_ONE value");
        checkEquals((byte) -19, Command.MEMORY_THREE.value(), "MEMORY_THREE value");
        checkEquals((byte) -50, Command.SAVE_MEMORY_ONE.value(), "SAVE_MEMORY_ONE value");
        checkEquals((byte) -49, Command.TEST_MEMORY.value(), "TEST_MEMORY value");
        checkEquals((byte) -15, Command.FULL_DOWN.value(), "FULL_DOWN value");
        checkEquals((byte) -14, Command.AUTO_ADJUST_ON.value(), "AUTO_ADJUST_ON value");
        checkEquals((byte) -22, Command.AUTO_ADJUST_OFF.value(), "AUTO_ADJUST_OFF value");
        checkEquals((byte) -21, Command.CALIBRATE.value(), "CALIBRATE value");
        checkEquals((byte) -23, Command.GET_FEATURES.value(), "GET_FEATURES value");
        checkEquals((byte) 65, Command.SENSOR_INSTALLED.value(), "SENSOR_INSTALLED value");
        checkEquals((byte) 64, Command.COLOR_INSTALLED.value(), "COLOR_INSTALLED value");
        checkEquals((byte) 6, Command.COLOR_RED.value(), "COLOR_RED value");
        checkEquals((byte) 5, Command.COLOR_GREEN.value(), "COLOR_GREEN value");
        checkEquals((byte) 3, Command.COLOR_BLUE.value(), "COLOR_BLUE value");
        checkEquals((byte) 4, Command.COLOR_YELLOW.value(), "COLOR_YELLOW value");
        checkEquals((byte) 2, Command.COLOR_MAGENTA.value(), "COLOR_MAGENTA value");
        checkEquals((byte) 1, Command.COLOR_CYAN.value(), "COLOR_CYAN value");
        checkEquals((byte) 0, Command.COLOR_WHITE.value(), "COLOR_WHITE value");
        checkEquals((byte) 7, Command.COLOR_BLACK.value(), "COLOR_BLACK value");
        checkEquals((byte) -70, Command.DEFINE_BACKLIGHT_COLOR.value(), "DEFINE_BACKLIGHT_COLOR value");
        checkEquals((byte) -71, Command.DEFINE_MEMORY_COLOR.value(), "DEFINE_MEMORY_COLOR value");
        checkEquals((byte) -65, Command.BACKLIGHT_10.value(), "BACKLIGHT_10 value");
        checkEquals((byte) -69, Command.BACKLIGHT_300.value(), "BACKLIGHT_300 value");
        checkEquals((byte) 63, Command.UPDATE_START.value(), "UPDATE_START value");
        checkEquals((byte) 60, Command.UPDATE_FINISH.value(), "UPDATE_FINISH value");

        // All values unique and round-trip through fromValue.
        java.util.Set<Byte> seen = new java.util.HashSet<>();
        for (Command command : Command.values()) {
            check(seen.add(command.value()), "duplicate wire value for " + command);
            check(command == Command.fromValue(command.value()), "fromValue roundtrip for " + command);
        }
        check(Command.fromValue((byte) 0x7F) == null, "unknown command value must map to null");
        check(Command.fromValue((byte) -1) == null, "unknown command value must map to null");

        check(Command.values().length == 62, "expected all 62 commands from the original enum");
    }

    private static void testCommandHelpers() {
        check(Command.MEMORY_ONE.isMemoryCommand(), "MEMORY_ONE is memory command");
        check(Command.MEMORY_TWO.isMemoryCommand(), "MEMORY_TWO is memory command");
        check(Command.MEMORY_THREE.isMemoryCommand(), "MEMORY_THREE is memory command");
        check(!Command.FULL_DOWN.isMemoryCommand(), "FULL_DOWN is not a recall memory command");
        check(!Command.SAVE_MEMORY_ONE.isMemoryCommand(), "SAVE_MEMORY_ONE is not a recall memory command");
        check(!Command.TEST_MEMORY.isMemoryCommand(), "TEST_MEMORY is not a recall memory command");

        check(Command.FRONT_UP.isPositionCommand(), "FRONT_UP is position command");
        check(Command.BACK_RIGHT_DOWN.isPositionCommand(), "BACK_RIGHT_DOWN is position command");
        check(Command.FULL_DOWN.isPositionCommand(), "FULL_DOWN is position command");
        check(Command.CALIBRATE.isPositionCommand(), "CALIBRATE is position command");
        check(!Command.WAKE_UP.isPositionCommand(), "WAKE_UP is not position command");
        check(!Command.FRONT_UP_PULSE.isPositionCommand(), "pulse is not position command");
        check(!Command.MEMORY_ONE.isPositionCommand(), "MEMORY_ONE is not position command");

        check(Command.MEMORY_ONE.specialColorTarget(), "MEMORY_ONE targets special color");
        check(Command.MEMORY_TWO.specialColorTarget(), "MEMORY_TWO targets special color");
        check(Command.MEMORY_THREE.specialColorTarget(), "MEMORY_THREE targets special color");
        check(Command.FULL_DOWN.specialColorTarget(), "FULL_DOWN targets special color");
        check(!Command.SAVE_MEMORY_ONE.specialColorTarget(), "SAVE_MEMORY_ONE targets backlight color");
        check(!Command.BACKLIGHT_60.specialColorTarget(), "BACKLIGHT_60 targets backlight color");
        check(!Command.WAKE_UP.specialColorTarget(), "WAKE_UP targets backlight color");
        check(!Command.COLOR_RED.specialColorTarget(), "COLOR_RED is not a color target command");
    }

    private static void testCommandFrame() {
        byte[] id = sampleId();
        for (Command command : Command.values()) {
            byte[] frame = Protocol.commandFrame(id, command);
            checkEquals(8, frame.length, "command frame length");
            for (int i = 0; i < 7; i++) {
                checkEquals(id[i], frame[i], "command frame prefix byte " + i);
            }
            checkEquals(command.value(), frame[7], "command frame last byte for " + command);
        }
    }

    private static void testFeatureQueryFrame() {
        byte[] id = sampleId();
        byte[] frame = Protocol.featureQueryFrame(id);
        checkEquals(8, frame.length, "feature query frame length");
        for (int i = 0; i < 7; i++) {
            checkEquals(id[i], frame[i], "feature query prefix byte " + i);
        }
        checkEquals(Command.GET_FEATURES.value(), frame[7], "feature query command byte");
    }

    private static void testColorFrame() {
        byte[] id = sampleId();
        // Expected wire byte per color.
        Map<ColorLight.Colors, Command> expectedColorCommand = new EnumMap<>(ColorLight.Colors.class);
        expectedColorCommand.put(ColorLight.Colors.RED, Command.COLOR_RED);
        expectedColorCommand.put(ColorLight.Colors.GREEN, Command.COLOR_GREEN);
        expectedColorCommand.put(ColorLight.Colors.BLUE, Command.COLOR_BLUE);
        expectedColorCommand.put(ColorLight.Colors.YELLOW, Command.COLOR_YELLOW);
        expectedColorCommand.put(ColorLight.Colors.MAGENTA, Command.COLOR_MAGENTA);
        expectedColorCommand.put(ColorLight.Colors.CYAN, Command.COLOR_CYAN);
        expectedColorCommand.put(ColorLight.Colors.WHITE, Command.COLOR_WHITE);
        expectedColorCommand.put(ColorLight.Colors.BLACK, Command.COLOR_BLACK);

        // Literal expected color byte values per Colors ordinal (wire compatibility).
        byte[] literalColorBytes = new byte[]{6, 5, 3, 4, 2, 1, 0, 7};

        for (ColorLight.Command target : ColorLight.Command.values()) {
            byte expectedTarget = target == ColorLight.Command.SPECIAL
                    ? Command.DEFINE_MEMORY_COLOR.value()
                    : Command.DEFINE_BACKLIGHT_COLOR.value();
            for (ColorLight.Colors color : ColorLight.Colors.values()) {
                byte[] frame = Protocol.colorFrame(id, new ColorLight(target, color));
                checkEquals(9, frame.length, "color frame length");
                for (int i = 0; i < 7; i++) {
                    checkEquals(id[i], frame[i], "color frame prefix byte " + i);
                }
                checkEquals(expectedTarget, frame[7], "color frame target byte for " + target);
                checkEquals(expectedColorCommand.get(color).value(), frame[8],
                        "color frame color byte for " + color);
                checkEquals(literalColorBytes[color.ordinal()], frame[8],
                        "literal color byte for " + color);
            }
        }
        // Spot-check target values explicitly.
        checkEquals(Command.DEFINE_MEMORY_COLOR.value(),
                Protocol.colorFrame(id, new ColorLight(ColorLight.Command.SPECIAL, ColorLight.Colors.RED))[7],
                "SPECIAL target byte");
        checkEquals(Command.DEFINE_BACKLIGHT_COLOR.value(),
                Protocol.colorFrame(id, new ColorLight(ColorLight.Command.BACKLIGHT, ColorLight.Colors.BLACK))[7],
                "BACKLIGHT target byte");
    }

    private static void testMemoryFrame() {
        byte[] id = sampleId();
        Command[] accepted = {
                Command.SAVE_MEMORY_ONE,
                Command.SAVE_MEMORY_TWO,
                Command.SAVE_MEMORY_THREE,
                Command.TEST_MEMORY
        };
        for (Command cmd : accepted) {
            byte[] frame = Protocol.memoryFrame(id, cmd, 11, 22, 33, 44);
            checkEquals(12, frame.length, "memory frame length");
            for (int i = 0; i < 7; i++) {
                checkEquals(id[i], frame[i], "memory frame prefix byte " + i);
            }
            checkEquals(cmd.value(), frame[7], "memory frame command byte for " + cmd);
            checkEquals((byte) 11, frame[8], "memory frame leftBack");
            checkEquals((byte) 22, frame[9], "memory frame rightBack");
            checkEquals((byte) 33, frame[10], "memory frame leftFront");
            checkEquals((byte) 44, frame[11], "memory frame rightFront");
        }
        Command[] rejected = {
                Command.MEMORY_ONE,
                Command.FULL_DOWN,
                Command.WAKE_UP,
                Command.NO_MEMORY_SELECTED
        };
        for (Command cmd : rejected) {
            expectIllegalArgument(() -> Protocol.memoryFrame(id, cmd, 0, 0, 0, 0),
                    "memoryFrame with " + cmd);
        }
        expectIllegalArgument(() -> Protocol.memoryFrame(id, null, 0, 0, 160, 20),
                "memoryFrame with null command");
    }

    private static void testStatusParsing() {
        // Full frame.
        Status status = Protocol.parseStatus(statusFrame(
                Command.COLOR_RED.value(),
                Command.COLOR_BLUE.value(),
                Command.BACKLIGHT_60.value(),
                Command.AUTO_ADJUST_ON.value(),
                Command.MEMORY_TWO.value()));
        check(status != null, "valid status frame must parse");
        checkEquals(ColorLight.Colors.RED, status.backlightColor, "backlight color");
        checkEquals(ColorLight.Colors.BLUE, status.specialColor, "special color");
        checkEquals(Integer.valueOf(60), status.backlightSeconds, "backlight seconds");
        checkEquals(Boolean.TRUE, status.autoEnabled, "auto enabled");
        checkEquals(Command.MEMORY_TWO, status.selected, "selected command");
        check(!status.fullDown, "fullDown false for MEMORY_TWO");

        // FULL_DOWN selection and auto off.
        Status fullDown = Protocol.parseStatus(statusFrame(
                Command.COLOR_WHITE.value(),
                Command.COLOR_BLACK.value(),
                Command.BACKLIGHT_300.value(),
                Command.AUTO_ADJUST_OFF.value(),
                Command.FULL_DOWN.value()));
        check(fullDown != null, "valid full down status frame must parse");
        checkEquals(ColorLight.Colors.WHITE, fullDown.backlightColor, "white backlight");
        checkEquals(ColorLight.Colors.BLACK, fullDown.specialColor, "black special");
        checkEquals(Integer.valueOf(300), fullDown.backlightSeconds, "300 seconds");
        checkEquals(Boolean.FALSE, fullDown.autoEnabled, "auto disabled");
        checkEquals(Command.FULL_DOWN, fullDown.selected, "FULL_DOWN selected");
        check(fullDown.fullDown, "fullDown true");
        check(!fullDown.selected.isMemoryCommand(), "FULL_DOWN not memory command");

        // Every color command maps correctly in fields 1 and 2.
        Map<Command, ColorLight.Colors> colorMapping = new LinkedHashMap<>();
        colorMapping.put(Command.COLOR_RED, ColorLight.Colors.RED);
        colorMapping.put(Command.COLOR_GREEN, ColorLight.Colors.GREEN);
        colorMapping.put(Command.COLOR_BLUE, ColorLight.Colors.BLUE);
        colorMapping.put(Command.COLOR_YELLOW, ColorLight.Colors.YELLOW);
        colorMapping.put(Command.COLOR_MAGENTA, ColorLight.Colors.MAGENTA);
        colorMapping.put(Command.COLOR_CYAN, ColorLight.Colors.CYAN);
        colorMapping.put(Command.COLOR_WHITE, ColorLight.Colors.WHITE);
        colorMapping.put(Command.COLOR_BLACK, ColorLight.Colors.BLACK);
        for (Map.Entry<Command, ColorLight.Colors> entry : colorMapping.entrySet()) {
            Status s = Protocol.parseStatus(statusFrame(
                    entry.getKey().value(), entry.getKey().value(),
                    Command.BACKLIGHT_30.value(), Command.AUTO_ADJUST_ON.value(),
                    Command.MEMORY_ONE.value()));
            check(s != null, "status frame for color " + entry.getKey());
            checkEquals(entry.getValue(), s.backlightColor, "backlight mapping for " + entry.getKey());
            checkEquals(entry.getValue(), s.specialColor, "special mapping for " + entry.getKey());
            checkEquals(Integer.valueOf(30), s.backlightSeconds, "30 seconds");
            checkEquals(Boolean.TRUE, s.autoEnabled, "auto on");
            checkEquals(Command.MEMORY_ONE, s.selected, "selected memory one");
            check(!s.fullDown, "not full down");
        }

        // Unknown bytes and non-color commands leave fields null.
        byte unknown = (byte) 0x7F;
        Status empty = Protocol.parseStatus(statusFrame(unknown, unknown, unknown, unknown, unknown));
        check(empty != null, "frame with unknown payload bytes still parses");
        check(empty.backlightColor == null, "invalid backlight color must be null");
        check(empty.specialColor == null, "invalid special color must be null");
        check(empty.backlightSeconds == null, "invalid backlight command must be null");
        check(empty.autoEnabled == null, "invalid auto command must be null");
        check(empty.selected == null, "invalid selected command must be null");
        check(!empty.fullDown, "fullDown false when selected unknown");

        // Non-color command bytes in fields 1/2 (known command, but not a color).
        Status nonColor = Protocol.parseStatus(statusFrame(
                Command.WAKE_UP.value(),
                Command.BACKLIGHT_60.value(),
                Command.COLOR_RED.value(),
                Command.WAKE_UP.value(),
                Command.WAKE_UP.value()));
        check(nonColor != null, "frame with non-color commands parses");
        check(nonColor.backlightColor == null, "non-color backlight command -> null color");
        check(nonColor.specialColor == null, "non-color special command -> null color");
        checkEquals(Integer.valueOf(10), nonColor.backlightSeconds,
                "known non-backlight command -> default 10 seconds");
        checkEquals(Boolean.FALSE, nonColor.autoEnabled,
                "known non-AUTO_ADJUST_ON command -> auto false");
        checkEquals(Command.WAKE_UP, nonColor.selected, "known selected command is kept");

        // Invalid frames return null.
        check(Protocol.parseStatus(null) == null, "null frame -> null");
        check(Protocol.parseStatus(new byte[6]) == null, "short frame -> null");
        check(Protocol.parseStatus(new byte[8]) == null, "long frame -> null");
        byte[] badStart = statusFrame(Command.COLOR_RED.value(), Command.COLOR_RED.value(),
                Command.BACKLIGHT_10.value(), Command.AUTO_ADJUST_ON.value(), Command.MEMORY_ONE.value());
        badStart[0] = Command.UPDATE_FINISH.value();
        check(Protocol.parseStatus(badStart) == null, "wrong start marker -> null");
        byte[] badEnd = statusFrame(Command.COLOR_RED.value(), Command.COLOR_RED.value(),
                Command.BACKLIGHT_10.value(), Command.AUTO_ADJUST_ON.value(), Command.MEMORY_ONE.value());
        badEnd[6] = (byte) 0;
        check(Protocol.parseStatus(badEnd) == null, "wrong finish marker -> null");
    }

    private static void testPulseVariants() {
        Map<Command, Command> expected = new LinkedHashMap<>();
        expected.put(Command.FRONT_UP, Command.FRONT_UP_PULSE);
        expected.put(Command.FRONT_DOWN, Command.FRONT_DOWN_PULSE);
        expected.put(Command.FRONT_LEFT_UP, Command.FRONT_LEFT_UP_PULSE);
        expected.put(Command.FRONT_LEFT_DOWN, Command.FRONT_LEFT_DOWN_PULSE);
        expected.put(Command.FRONT_RIGHT_UP, Command.FRONT_RIGHT_UP_PULSE);
        expected.put(Command.FRONT_RIGHT_DOWN, Command.FRONT_RIGHT_DOWN_PULSE);
        expected.put(Command.BACK_UP, Command.BACK_UP_PULSE);
        expected.put(Command.BACK_DOWN, Command.BACK_DOWN_PULSE);
        expected.put(Command.BACK_LEFT_UP, Command.BACK_LEFT_UP_PULSE);
        expected.put(Command.BACK_LEFT_DOWN, Command.BACK_LEFT_DOWN_PULSE);
        expected.put(Command.BACK_RIGHT_UP, Command.BACK_RIGHT_UP_PULSE);
        expected.put(Command.BACK_RIGHT_DOWN, Command.BACK_RIGHT_DOWN_PULSE);

        for (Command command : Command.values()) {
            Command variant = command.pulseVariant();
            if (expected.containsKey(command)) {
                checkEquals(expected.get(command), variant, "pulse variant of " + command);
            } else {
                check(variant == command, "non-directional command must return itself: " + command);
            }
        }
    }

    private static void testFullDownAction() {
        final int outgoing = checks;

        // Pulse on: one tap enqueues front then rear pulse once each, FIFO,
        // never uses FULL_DOWN, and repeats the same ordered pair while held.
        SimulatedTransport pulse = new SimulatedTransport();
        checkEquals(FullDownAction.Outcome.PULSE_PAIR_SENT,
                FullDownAction.sendTap(pulse, true), "pulse tap outcome");
        checkEquals(Arrays.asList(Command.FRONT_DOWN_PULSE, Command.BACK_DOWN_PULSE),
                pulse.attempted, "pulse tap attempted order");
        checkEquals(Arrays.asList(Command.FRONT_DOWN_PULSE, Command.BACK_DOWN_PULSE),
                pulse.drainQueue(), "pulse tap BLE FIFO order");
        check(!pulse.attempted.contains(Command.FULL_DOWN), "pulse tap never uses FULL_DOWN");
        check(FullDownAction.repeatsWhileHeld(true), "pulse mode must repeat while held");
        // Advance the simulated queue: no deferred/extra frame appears later.
        check(pulse.drainQueue().isEmpty(), "pulse tap leaves no extra frame behind");

        // Multiple taps/hold-repeat ticks each produce their own ordered pair.
        SimulatedTransport repeatedTaps = new SimulatedTransport();
        FullDownAction.sendTap(repeatedTaps, true);
        FullDownAction.sendTap(repeatedTaps, true);
        FullDownAction.sendTap(repeatedTaps, true);
        checkEquals(Arrays.asList(
                Command.FRONT_DOWN_PULSE, Command.BACK_DOWN_PULSE,
                Command.FRONT_DOWN_PULSE, Command.BACK_DOWN_PULSE,
                Command.FRONT_DOWN_PULSE, Command.BACK_DOWN_PULSE),
                repeatedTaps.drainQueue(), "three taps/hold ticks enqueue three ordered pairs");

        // Pulse on, front rejected: abort before rear, nothing queued, no fallback.
        SimulatedTransport frontFail = new SimulatedTransport();
        frontFail.rejectAttemptNumber = 1;
        checkEquals(FullDownAction.Outcome.PULSE_FRONT_FAILED,
                FullDownAction.sendTap(frontFail, true), "front failure outcome");
        checkEquals(Arrays.asList(Command.FRONT_DOWN_PULSE), frontFail.attempted,
                "front failure aborts before rear attempt");
        check(frontFail.accepted.isEmpty(), "front failure enqueues nothing");
        check(frontFail.pending.isEmpty(), "front failure leaves queue empty");
        check(!frontFail.attempted.contains(Command.FULL_DOWN),
                "front failure has no FULL_DOWN fallback");

        // Pulse on, rear rejected after front accepted: partial pair is reported;
        // only the front frame remains queued, with no retry and no FULL_DOWN.
        SimulatedTransport rearFail = new SimulatedTransport();
        rearFail.rejectAttemptNumber = 2;
        checkEquals(FullDownAction.Outcome.PULSE_REAR_FAILED,
                FullDownAction.sendTap(rearFail, true), "rear failure outcome");
        checkEquals(Arrays.asList(Command.FRONT_DOWN_PULSE, Command.BACK_DOWN_PULSE),
                rearFail.attempted, "rear failure tries each pulse exactly once");
        checkEquals(Arrays.asList(Command.FRONT_DOWN_PULSE), rearFail.accepted,
                "rear failure leaves only the front frame queued");
        checkEquals(Arrays.asList(Command.FRONT_DOWN_PULSE), rearFail.drainQueue(),
                "rear failure queue keeps only front frame");
        check(!rearFail.attempted.contains(Command.FULL_DOWN),
                "rear failure has no retry and no FULL_DOWN fallback");

        // Pulse off: preserve legacy single FULL_DOWN and hold-repeat semantics.
        SimulatedTransport legacy = new SimulatedTransport();
        checkEquals(FullDownAction.Outcome.FULL_DOWN_SENT,
                FullDownAction.sendTap(legacy, false), "pulse off legacy outcome");
        checkEquals(Arrays.asList(Command.FULL_DOWN), legacy.attempted,
                "pulse off attempts exactly one FULL_DOWN");
        checkEquals(Arrays.asList(Command.FULL_DOWN), legacy.drainQueue(),
                "pulse off sends exactly one FULL_DOWN");
        check(FullDownAction.repeatsWhileHeld(false), "pulse off keeps hold-repeat");
        check(FullDownAction.repeatsWhileHeld(true), "pulse on also keeps hold-repeat");

        SimulatedTransport legacyFail = new SimulatedTransport();
        legacyFail.rejectAttemptNumber = 1;
        checkEquals(FullDownAction.Outcome.FULL_DOWN_FAILED,
                FullDownAction.sendTap(legacyFail, false), "pulse off failure outcome");
        checkEquals(Arrays.asList(Command.FULL_DOWN), legacyFail.attempted,
                "pulse off failure is not retried");
        check(legacyFail.accepted.isEmpty(), "pulse off failure enqueues nothing");

        expectIllegalArgument(() -> FullDownAction.sendTap(null, true), "null transport");
        expectIllegalArgument(() -> FullDownAction.sendTap(null, false), "null transport legacy");

        check(checks > outgoing, "full-down action assertions executed");
    }

    /** Simulates the existing ordered BLE write queue on the PC. */
    private static final class SimulatedTransport implements FullDownAction.Transport {
        final List<Command> attempted = new ArrayList<>();
        final List<Command> accepted = new ArrayList<>();
        final Deque<Command> pending = new ArrayDeque<>();
        int rejectAttemptNumber = -1;

        @Override
        public boolean write(Command command) {
            attempted.add(command);
            if (attempted.size() == rejectAttemptNumber) {
                return false;
            }
            accepted.add(command);
            pending.addLast(command);
            return true;
        }

        List<Command> drainQueue() {
            List<Command> drained = new ArrayList<>(pending);
            pending.clear();
            return drained;
        }
    }

    private static void testBacklightSeconds() {
        checkEquals(30, Command.BACKLIGHT_30.backlightSeconds(), "BACKLIGHT_30");
        checkEquals(60, Command.BACKLIGHT_60.backlightSeconds(), "BACKLIGHT_60");
        checkEquals(120, Command.BACKLIGHT_120.backlightSeconds(), "BACKLIGHT_120");
        checkEquals(300, Command.BACKLIGHT_300.backlightSeconds(), "BACKLIGHT_300");
        checkEquals(10, Command.BACKLIGHT_10.backlightSeconds(), "BACKLIGHT_10");
        checkEquals(10, Command.WAKE_UP.backlightSeconds(), "other commands default to 10");
        checkEquals(10, Command.MEMORY_ONE.backlightSeconds(), "memory command defaults to 10");
    }

    private static void testColorLightSerialization() {
        Map<ColorLight.Command, ColorLight.Colors> colors = new LinkedHashMap<>();
        colors.put(ColorLight.Command.BACKLIGHT, ColorLight.Colors.WHITE);
        colors.put(ColorLight.Command.SPECIAL, ColorLight.Colors.RED);

        String serialized = ColorLight.toString(colors);
        checkEquals("Backlight-6/Comandos especiais-0", serialized, "serialized color format");
        Map<ColorLight.Command, ColorLight.Colors> parsed = ColorLight.fromString(serialized);
        checkEquals(2, parsed.size(), "parsed color count");
        checkEquals(ColorLight.Colors.WHITE, parsed.get(ColorLight.Command.BACKLIGHT), "parsed backlight");
        checkEquals(ColorLight.Colors.RED, parsed.get(ColorLight.Command.SPECIAL), "parsed special");

        // Round-trip every combination.
        for (ColorLight.Colors backlight : ColorLight.Colors.values()) {
            for (ColorLight.Colors special : ColorLight.Colors.values()) {
                Map<ColorLight.Command, ColorLight.Colors> source = new LinkedHashMap<>();
                source.put(ColorLight.Command.BACKLIGHT, backlight);
                source.put(ColorLight.Command.SPECIAL, special);
                Map<ColorLight.Command, ColorLight.Colors> roundTrip =
                        ColorLight.fromString(ColorLight.toString(source));
                checkEquals(backlight, roundTrip.get(ColorLight.Command.BACKLIGHT),
                        "roundtrip backlight " + backlight);
                checkEquals(special, roundTrip.get(ColorLight.Command.SPECIAL),
                        "roundtrip special " + special);
            }
        }

        // Tolerant parsing.
        checkEquals(0, ColorLight.fromString(null).size(), "fromString(null) -> empty");
        checkEquals(0, ColorLight.fromString("").size(), "fromString(empty) -> empty");
        checkEquals(0, ColorLight.fromString("garbage/no-dash/Backlight-99/Backlight-abc/Backlight-/ Unknown-3").size(),
                "unknown/malformed entries skipped");
        Map<ColorLight.Command, ColorLight.Colors> partial =
                ColorLight.fromString("Backlight-1/Comandos especiais-99/Backlight-2");
        checkEquals(ColorLight.Colors.BLUE, partial.get(ColorLight.Command.BACKLIGHT),
                "last valid entry wins for duplicate command");
        check(partial.get(ColorLight.Command.SPECIAL) == null, "unknown color value skipped");

        checkEquals("", ColorLight.toString(null), "toString(null) -> empty");
        checkEquals("", ColorLight.toString(new LinkedHashMap<>()), "toString(empty) -> empty");

        ColorLight light = new ColorLight(ColorLight.Command.SPECIAL, ColorLight.Colors.CYAN);
        checkEquals(ColorLight.Command.SPECIAL, light.getCommand(), "getCommand");
        checkEquals(ColorLight.Colors.CYAN, light.getColor(), "getColor");

        checkEquals(ColorLight.Command.BACKLIGHT, ColorLight.Command.fromValue("Backlight"), "fromValue Backlight");
        checkEquals(ColorLight.Command.SPECIAL, ColorLight.Command.fromValue("Comandos especiais"),
                "fromValue Comandos especiais");
        check(ColorLight.Command.fromValue(null) == null, "Command.fromValue(null) -> null");
        check(ColorLight.Command.fromValue("nope") == null, "Command.fromValue(unknown) -> null");
    }

    private static void testColorLightFromSystemColor() {
        checkEquals(ColorLight.Colors.RED, ColorLight.fromSystemColor(Command.COLOR_RED), "COLOR_RED");
        checkEquals(ColorLight.Colors.GREEN, ColorLight.fromSystemColor(Command.COLOR_GREEN), "COLOR_GREEN");
        checkEquals(ColorLight.Colors.BLUE, ColorLight.fromSystemColor(Command.COLOR_BLUE), "COLOR_BLUE");
        checkEquals(ColorLight.Colors.YELLOW, ColorLight.fromSystemColor(Command.COLOR_YELLOW), "COLOR_YELLOW");
        checkEquals(ColorLight.Colors.MAGENTA, ColorLight.fromSystemColor(Command.COLOR_MAGENTA), "COLOR_MAGENTA");
        checkEquals(ColorLight.Colors.CYAN, ColorLight.fromSystemColor(Command.COLOR_CYAN), "COLOR_CYAN");
        checkEquals(ColorLight.Colors.WHITE, ColorLight.fromSystemColor(Command.COLOR_WHITE), "COLOR_WHITE");
        checkEquals(ColorLight.Colors.BLACK, ColorLight.fromSystemColor(Command.COLOR_BLACK), "COLOR_BLACK");
        checkEquals(ColorLight.Colors.BLACK, ColorLight.fromSystemColor(Command.WAKE_UP), "non-color defaults to BLACK");
        checkEquals(ColorLight.Colors.BLACK, ColorLight.fromSystemColor(null), "null defaults to BLACK");
    }

    private static void testColorsEnum() {
        checkEquals(0, ColorLight.Colors.RED.value(), "RED value");
        checkEquals(1, ColorLight.Colors.GREEN.value(), "GREEN value");
        checkEquals(2, ColorLight.Colors.BLUE.value(), "BLUE value");
        checkEquals(3, ColorLight.Colors.YELLOW.value(), "YELLOW value");
        checkEquals(4, ColorLight.Colors.MAGENTA.value(), "MAGENTA value");
        checkEquals(5, ColorLight.Colors.CYAN.value(), "CYAN value");
        checkEquals(6, ColorLight.Colors.WHITE.value(), "WHITE value");
        checkEquals(7, ColorLight.Colors.BLACK.value(), "BLACK value");
        for (ColorLight.Colors color : ColorLight.Colors.values()) {
            check(color == ColorLight.Colors.fromInt(color.value()), "fromInt roundtrip for " + color);
            checkEquals(0xFF, (color.uiColor() >>> 24) & 0xFF, "uiColor opaque for " + color);
        }
        check(ColorLight.Colors.fromInt(8) == null, "fromInt unknown -> null");
        check(ColorLight.Colors.fromInt(-1) == null, "fromInt negative -> null");
        // BLACK must be dark (low luminance).
        int black = ColorLight.Colors.BLACK.uiColor();
        int blackLuma = (((black >> 16) & 0xFF) + ((black >> 8) & 0xFF) + (black & 0xFF)) / 3;
        check(blackLuma < 64, "BLACK uiColor must be dark");
    }

    private static void testInvalidArguments() {
        byte[] id = sampleId();
        expectIllegalArgument(() -> Protocol.commandFrame(null, Command.WAKE_UP), "commandFrame null id");
        expectIllegalArgument(() -> Protocol.commandFrame(new byte[6], Command.WAKE_UP), "commandFrame short id");
        expectIllegalArgument(() -> Protocol.commandFrame(new byte[8], Command.WAKE_UP), "commandFrame long id");
        expectIllegalArgument(() -> Protocol.commandFrame(id, null), "commandFrame null cmd");
        expectIllegalArgument(() -> Protocol.featureQueryFrame(null), "featureQueryFrame null id");
        expectIllegalArgument(() -> Protocol.featureQueryFrame(new byte[6]), "featureQueryFrame short id");
        expectIllegalArgument(() -> Protocol.colorFrame(null, new ColorLight(ColorLight.Command.BACKLIGHT, ColorLight.Colors.RED)),
                "colorFrame null id");
        expectIllegalArgument(() -> Protocol.colorFrame(new byte[6], new ColorLight(ColorLight.Command.BACKLIGHT, ColorLight.Colors.RED)),
                "colorFrame short id");
        expectIllegalArgument(() -> Protocol.colorFrame(id, null), "colorFrame null colorLight");
        expectIllegalArgument(() -> Protocol.colorFrame(id, new ColorLight(null, ColorLight.Colors.RED)),
                "colorFrame null target");
        expectIllegalArgument(() -> Protocol.colorFrame(id, new ColorLight(ColorLight.Command.BACKLIGHT, null)),
                "colorFrame null color");
        expectIllegalArgument(() -> Protocol.memoryFrame(null, Command.TEST_MEMORY, 0, 0, 0, 0),
                "memoryFrame null id");
        expectIllegalArgument(() -> Protocol.memoryFrame(new byte[6], Command.TEST_MEMORY, 0, 0, 0, 0),
                "memoryFrame short id");
    }
}
