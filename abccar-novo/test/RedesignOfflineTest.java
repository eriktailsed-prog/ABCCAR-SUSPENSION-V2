import br.eriktails.abccar.ble.ConnectionState;
import br.eriktails.abccar.ui.CompactHomeLayout;
import br.eriktails.abccar.ui.ConnectionStatusText;
import br.eriktails.abccar.ui.DiagnosticLog;
import br.eriktails.abccar.ui.LightDraft;

import java.util.List;

/**
 * Plain-JVM offline tests for the pure-Java helpers used by the redesigned
 * screens. No Android, BLE, device, emulator or network is used.
 */
public class RedesignOfflineTest {
    private static int checks = 0;

    public static void main(String[] args) {
        testConnectionLabels();
        testLogParsingAndFilters();
        testRedaction();
        testPlaceholdersAndEmpty();
        testStableKeys();
        testLightDraft();
        testCompactHomeLayout();
        if (checks == 0) throw new AssertionError("No checks executed");
        System.out.println("REDESIGN_TESTS_OK (" + checks + " checks)");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    private static void eq(Object expected, Object actual, String message) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + " expected=" + expected + " actual=" + actual);
        }
    }

    private static void testConnectionLabels() {
        ConnectionStatusText.Status s = ConnectionStatusText.from(ConnectionState.READY, true, true);
        eq("Conectado", s.label, "ready label");
        eq(ConnectionStatusText.Tone.SUCCESS, s.tone, "ready tone");

        s = ConnectionStatusText.from(ConnectionState.READY, false, true);
        eq("Sem permissão", s.label, "missing permission label");
        eq(ConnectionStatusText.Tone.DANGER, s.tone, "missing permission tone");

        s = ConnectionStatusText.from(ConnectionState.DISCONNECTED, true, false);
        eq("Bluetooth desligado", s.label, "bluetooth off label");
        eq(ConnectionStatusText.Tone.DANGER, s.tone, "bluetooth off tone");

        s = ConnectionStatusText.from(ConnectionState.CONNECTING, true, true);
        eq("Conectando", s.label, "connecting label");
        eq(ConnectionStatusText.Tone.WARN, s.tone, "connecting tone");

        s = ConnectionStatusText.from(ConnectionState.DISCOVERING, true, true);
        eq("Conectando", s.label, "discovering label");

        s = ConnectionStatusText.from(ConnectionState.SCANNING, true, true);
        eq("Escaneando", s.label, "scanning label");
        eq(ConnectionStatusText.Tone.WARN, s.tone, "scanning tone");

        s = ConnectionStatusText.from(ConnectionState.ERROR, true, true);
        eq("Erro", s.label, "error label");
        eq(ConnectionStatusText.Tone.DANGER, s.tone, "error tone");

        s = ConnectionStatusText.from(ConnectionState.BLUETOOTH_OFF, true, true);
        eq("Bluetooth desligado", s.label, "bluetooth off state label");

        s = ConnectionStatusText.from(ConnectionState.DISCONNECTED, true, true);
        eq("Desconectado", s.label, "disconnected label");
        eq(ConnectionStatusText.Tone.NEUTRAL, s.tone, "disconnected tone");

        s = ConnectionStatusText.from(null, true, true);
        eq("Desconectado", s.label, "null state defaults to disconnected");
    }

    private static void testLogParsingAndFilters() {
        String raw = ""
                + "2026-12-21 17:46:38.120 E/GATT: erro de conexão status=133\n"
                + "    java.lang.RuntimeException: falha simulada\n"
                + "    at Example.call(Example.java:10)\n"
                + "2026-12-21 17:46:42.000 I/BLE: estado=READY\n"
                + "2026-12-21 17:58:42.500 I/CMD: FRONT_DOWN_PULSE ok=true\n"
                + "2026-12-21 17:58:43.000 I/WATCH: comando=MEMORY_ONE ok=true\n"
                + "2026-12-21 17:58:44.000 I/SETTINGS: backup exportado\n"
                + "2026-12-21 17:58:45.000 W/MAIN: permissões BLE negadas\n";
        List<DiagnosticLog.Event> events = DiagnosticLog.parse(raw);
        eq(6, events.size(), "parsed event count");
        eq(DiagnosticLog.Category.ERROR, events.get(0).category, "E/GATT error category");
        eq("17:46:38", events.get(0).time, "event time display");
        check(events.get(0).detail.contains("RuntimeException"), "continuation attached to detail");
        eq(DiagnosticLog.Category.CONNECTION, events.get(1).category, "BLE connection category");
        eq(DiagnosticLog.Category.COMMAND, events.get(2).category, "CMD command category");
        eq(DiagnosticLog.Category.COMMAND, events.get(3).category, "WATCH command category");
        eq(DiagnosticLog.Category.OTHER, events.get(4).category, "backup other category");
        eq(DiagnosticLog.Category.ERROR, events.get(5).category, "warning failure error category");

        eq(6, DiagnosticLog.filter(events, DiagnosticLog.FILTER_ALL).size(), "filter all");
        eq(1, DiagnosticLog.filter(events, DiagnosticLog.FILTER_CONNECTION).size(), "filter connection");
        eq(2, DiagnosticLog.filter(events, DiagnosticLog.FILTER_COMMAND).size(), "filter command");
        eq(2, DiagnosticLog.filter(events, DiagnosticLog.FILTER_ERROR).size(), "filter error");
        eq(6, DiagnosticLog.filter(events, "desconhecido").size(), "unknown filter falls back to all");
        eq(0, DiagnosticLog.filter(null, DiagnosticLog.FILTER_ALL).size(), "null event list");
    }

    private static void testRedaction() {
        String raw = "2026-12-21 17:59:00.000 I/BLE: connect() chamado para addr=AA:BB:CC:DD:EE:FF\n"
                + "2026-12-21 17:59:01.000 I/SETTINGS: identifier=YWJjZGVmZw== salvo\n";
        List<DiagnosticLog.Event> events = DiagnosticLog.parse(raw);
        eq(2, events.size(), "redaction event count");
        check(!events.get(0).message.contains("AA:BB:CC:DD:EE:FF"), "MAC removed from message");
        check(events.get(0).message.contains("[endereço omitido]"), "MAC replacement visible");
        check(!events.get(0).detail.contains("AA:BB:CC:DD:EE:FF"), "MAC removed from detail");
        check(!events.get(1).message.contains("YWJjZGVmZw=="), "identifier removed");
        check(events.get(1).message.contains("identifier=[omitido]"), "identifier replacement");
        check(!events.get(1).detail.contains("YWJjZGVmZw=="), "identifier removed from detail");

        eq("", DiagnosticLog.redact(null), "redact null");
        eq("texto normal", DiagnosticLog.redact("texto normal"), "redact plain text");
        eq("estado=READY", DiagnosticLog.redact("estado=READY"), "redact leaves state intact");
    }

    private static void testPlaceholdersAndEmpty() {
        eq(0, DiagnosticLog.parse(null).size(), "parse null");
        eq(0, DiagnosticLog.parse("").size(), "parse empty");
        eq(0, DiagnosticLog.parse("(sem registros de diagnóstico)").size(), "ignore no-log placeholder");
        eq(0, DiagnosticLog.parse("(sem contexto)").size(), "ignore no-context placeholder");
        eq(0, DiagnosticLog.parse("(falha ao ler diagnóstico: IOException)").size(), "ignore read failure placeholder");
    }

    private static void testStableKeys() {
        String raw = "2026-12-21 18:00:00.000 I/CMD: MEMORY_ONE ok=true\n"
                + "2026-12-21 18:00:01.000 I/MAIN: permissões BLE concedidas; conectando\n";
        List<DiagnosticLog.Event> first = DiagnosticLog.parse(raw);
        List<DiagnosticLog.Event> second = DiagnosticLog.parse(raw);
        eq(first.get(0).key, second.get(0).key, "stable event key for expansion state");
        eq(first.get(1).key, second.get(1).key, "stable second event key");
        eq("MEMORY_ONE ok=true", first.get(0).message, "real message preserved");
        check(first.get(0).detail.startsWith("2026-12-21 18:00:00.000 I/CMD:"), "detail keeps technical header");
    }

    private static void testLightDraft() {
        LightDraft draft = new LightDraft(br.eriktails.abccar.core.ColorLight.Command.BACKLIGHT,
                br.eriktails.abccar.core.ColorLight.Colors.RED);
        eq(br.eriktails.abccar.core.ColorLight.Colors.RED, draft.getDraft(), "initial draft equals saved");
        draft.select(br.eriktails.abccar.core.ColorLight.Colors.BLUE);
        eq(br.eriktails.abccar.core.ColorLight.Colors.BLUE, draft.getDraft(), "local selection updates preview draft");
        eq(br.eriktails.abccar.core.ColorLight.Colors.RED, draft.getSaved(), "local selection keeps saved color");
        draft.cancel();
        eq(br.eriktails.abccar.core.ColorLight.Colors.RED, draft.getDraft(), "cancel restores previous color");
        draft.select(br.eriktails.abccar.core.ColorLight.Colors.GREEN);
        draft.commit();
        eq(br.eriktails.abccar.core.ColorLight.Colors.GREEN, draft.getSaved(), "commit stores only saved color");
        draft.select(br.eriktails.abccar.core.ColorLight.Colors.BLACK);
        eq(br.eriktails.abccar.core.ColorLight.Colors.BLACK, draft.getDraft(), "no-color preview draft");
        draft.cancel();
        eq(br.eriktails.abccar.core.ColorLight.Colors.GREEN, draft.getDraft(), "cancel after commit restores committed color");

        LightDraft defaults = new LightDraft(null, null);
        eq(br.eriktails.abccar.core.ColorLight.Command.BACKLIGHT, defaults.getCommand(), "null command default");
        eq(br.eriktails.abccar.core.ColorLight.Colors.BLACK, defaults.getDraft(), "null saved defaults to no color");
        defaults.select(null);
        eq(br.eriktails.abccar.core.ColorLight.Colors.BLACK, defaults.getDraft(), "null selection ignored");
    }

    private static void testCompactHomeLayout() {
        check(CompactHomeLayout.fitsS23Default(), "compact home fits S23 default viewport without scrolling");
        check(CompactHomeLayout.spareHeightOnS23Dp() > 0, "compact home keeps positive spare height on S23");
        check(CompactHomeLayout.touchTargetsMeetMinimum(), "compact touch targets are at least 48dp");
        check(CompactHomeLayout.heroIsSmallerThanPrevious(), "compact hero is smaller than the previous hero");
        eq(58, CompactHomeLayout.TOP_BAR_DP, "top bar is one fixed-height row");
        eq(384, CompactHomeLayout.S23_WIDTH_DP, "S23 usable width in dp");
        eq(775, CompactHomeLayout.S23_AVAILABLE_HEIGHT_DP, "S23 usable height in dp");
    }
}
