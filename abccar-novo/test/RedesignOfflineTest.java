import br.eriktails.abccar.ble.ConnectionState;
import br.eriktails.abccar.ui.CompactHomeLayout;
import br.eriktails.abccar.ui.ConnectionStatusText;
import br.eriktails.abccar.ui.DiagnosticLog;
import br.eriktails.abccar.ui.LightDraft;
import br.eriktails.abccar.ui.SuspensionCarMath;
import br.eriktails.abccar.ui.SuspensionCarMotion;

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
        testSuspensionCarMath();
        testSuspensionCarMotionRegression();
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
        eq(22, CompactHomeLayout.spareHeightOnS23Dp(), "compact home spare height on S23");
        eq(753, CompactHomeLayout.totalHeightDp(), "compact home total height budget");
        check(CompactHomeLayout.touchTargetsMeetMinimum(), "compact touch targets are at least 48dp");
        eq(58, CompactHomeLayout.TOP_BAR_DP, "top bar is one fixed-height row");
        eq(384, CompactHomeLayout.S23_WIDTH_DP, "S23 usable width in dp");
        eq(775, CompactHomeLayout.S23_AVAILABLE_HEIGHT_DP, "S23 usable height in dp");
        eq(163, CompactHomeLayout.CAR_SCENE_HEIGHT_DP, "car scene height follows 851x360 aspect");
    }

    private static void testSuspensionCarMotionRegression() {
        SuspensionCarMath.Transform t1 = SuspensionCarMath.forState(SuspensionCarMath.STATE_MEMORIA_1);
        SuspensionCarMath.Transform t2 = SuspensionCarMath.forState(SuspensionCarMath.STATE_MEMORIA_2);

        SuspensionCarMotion motion = new SuspensionCarMotion();
        check(!motion.setState(SuspensionCarMath.STATE_TUDO_BAIXO, true),
                "same initial target with animate=true is idempotent");
        check(motion.setState(SuspensionCarMath.STATE_MEMORIA_1, true),
                "first memory transition starts");
        check(motion.isAnimating(), "transition is active");
        long generation = motion.getGeneration();
        float startTy = motion.getCurrentTy();

        // Repeated status while moving must not cancel/restart/snap.
        motion.applyProgress(bezierY(0.35f));
        float midTy = motion.getCurrentTy();
        check(midTy < startTy && midTy > t1.ty, "intermediate frame lies between start and target");
        check(!motion.setState(SuspensionCarMath.STATE_MEMORIA_1, true),
                "repeated status for same target during movement is a no-op");
        eq(generation, motion.getGeneration(), "repeat during movement keeps generation");
        check(motion.isAnimating(), "repeat during movement keeps animation active");
        near(midTy, motion.getCurrentTy(), 0f, "repeat during movement keeps current frame");

        motion.applyProgress(bezierY(0.55f));
        float laterTy = motion.getCurrentTy();
        check(laterTy < midTy && laterTy > t1.ty, "animation advances and does not snap to target");
        motion.applyProgress(1f);
        check(!motion.isAnimating(), "animation finishes at target");
        near(t1.ty, motion.getCurrentTy(), 1e-5f, "finished frame equals memory 1 target");
        check(!motion.setState(SuspensionCarMath.STATE_MEMORIA_1, true),
                "repeated status after completion is idempotent");
        check(motion.setState(SuspensionCarMath.STATE_MEMORIA_1, false),
                "explicit snap is accepted");
        check(!motion.isAnimating(), "explicit snap does not animate");
        near(t1.ty, motion.getCurrentTy(), 1e-5f, "explicit snap frame equals target");

        // Quick switch: new target starts from the currently displayed frame.
        SuspensionCarMotion quick = new SuspensionCarMotion();
        check(quick.setState(SuspensionCarMath.STATE_MEMORIA_1, true), "quick test starts memory 1");
        quick.applyProgress(bezierY(0.4f));
        float handoffAngle = quick.getCurrentAngle();
        float handoffTx = quick.getCurrentTx();
        float handoffTy = quick.getCurrentTy();
        long beforeSwitch = quick.getGeneration();
        check(quick.setState(SuspensionCarMath.STATE_MEMORIA_2, true), "quick switch to memory 2 starts");
        eq(beforeSwitch + 1, quick.getGeneration(), "quick switch increments generation");
        near(handoffAngle, quick.getCurrentAngle(), 0f, "quick switch keeps angle frame as start");
        near(handoffTx, quick.getCurrentTx(), 0f, "quick switch keeps tx frame as start");
        near(handoffTy, quick.getCurrentTy(), 0f, "quick switch keeps ty frame as start");
        quick.applyProgress(bezierY(0.2f));
        check((quick.getCurrentTy() - handoffTy) * (t2.ty - handoffTy) > 0f,
                "quick switch moves toward new target");
        check(Math.abs(quick.getCurrentTy() - t2.ty) > 1e-3f,
                "quick switch frame is intermediate, not snapped to target");
        quick.applyProgress(1f);
        near(t2.ty, quick.getCurrentTy(), 1e-5f, "quick switch finishes at memory 2 target");

        // Canceled transition can be restarted for the same target from its held frame.
        SuspensionCarMotion canceled = new SuspensionCarMotion();
        check(canceled.setState(SuspensionCarMath.STATE_MEMORIA_1, true), "cancel test starts");
        canceled.applyProgress(bezierY(0.5f));
        float heldTy = canceled.getCurrentTy();
        canceled.cancel();
        check(!canceled.isAnimating(), "cancel stops active transition");
        near(heldTy, canceled.getCurrentTy(), 0f, "cancel keeps held frame");
        check(canceled.setState(SuspensionCarMath.STATE_MEMORIA_1, true),
                "same target after cancel restarts from held frame");
        near(heldTy, canceled.getCurrentTy(), 0f, "restart starts from held frame");
        canceled.applyProgress(bezierY(0.5f));
        check(Math.abs(canceled.getCurrentTy() - heldTy) > 1e-4f,
                "restarted transition advances from held frame");
    }

    /** CSS cubic-bezier(BEZIER_*) evaluated for tests (same curve as PathInterpolator). */
    private static float bezierY(float x) {
        float x1 = SuspensionCarMath.BEZIER_X1;
        float y1 = SuspensionCarMath.BEZIER_Y1;
        float x2 = SuspensionCarMath.BEZIER_X2;
        float y2 = SuspensionCarMath.BEZIER_Y2;
        float lo = 0f;
        float hi = 1f;
        for (int i = 0; i < 30; i++) {
            float mid = (lo + hi) / 2f;
            float estimate = bezierAxis(mid, x1, x2);
            if (estimate < x) lo = mid;
            else hi = mid;
        }
        float t = (lo + hi) / 2f;
        return bezierAxis(t, y1, y2);
    }

    private static float bezierAxis(float t, float p1, float p2) {
        float u = 1f - t;
        return 3f * u * u * t * p1 + 3f * u * t * t * p2 + t * t * t;
    }

    private static void near(float expected, float actual, float epsilon, String message) {
        checks++;
        if (Math.abs(expected - actual) > epsilon) {
            throw new AssertionError(message + " expected=" + expected + " actual=" + actual);
        }
    }

    private static void testSuspensionCarMath() {
        eq(SuspensionCarMath.STATE_COUNT, SuspensionCarMath.FRONT_CM.length, "front height states");
        eq(4, SuspensionCarMath.FRONT_CM.length, "front state count");
        near(0f, SuspensionCarMath.frontCm(0), 1e-6f, "tudo baixo front cm");
        near(0f, SuspensionCarMath.rearCm(0), 1e-6f, "tudo baixo rear cm");
        near(4f, SuspensionCarMath.frontCm(1), 1e-6f, "memory 1 front cm");
        near(6f, SuspensionCarMath.rearCm(1), 1e-6f, "memory 1 rear cm");
        near(7f, SuspensionCarMath.frontCm(2), 1e-6f, "memory 2 front cm");
        near(9f, SuspensionCarMath.rearCm(2), 1e-6f, "memory 2 rear cm");
        near(10f, SuspensionCarMath.frontCm(3), 1e-6f, "memory 3 front cm");
        near(13f, SuspensionCarMath.rearCm(3), 1e-6f, "memory 3 rear cm");

        near(850f, (float) SuspensionCarMath.DURATION_MS, 0f, "body duration ms");
        near(850f, (float) SuspensionCarMath.ORIGINAL_FADE_IN_DELAY_MS, 0f, "original delay ms");
        near(160f, (float) SuspensionCarMath.ORIGINAL_FADE_MS, 0f, "original fade ms");
        near(0.35f, SuspensionCarMath.BEZIER_X1, 0f, "bezier x1");
        near(0.05f, SuspensionCarMath.BEZIER_Y1, 0f, "bezier y1");
        near(0.20f, SuspensionCarMath.BEZIER_X2, 0f, "bezier x2");
        near(1f, SuspensionCarMath.BEZIER_Y2, 0f, "bezier y2");

        SuspensionCarMath.Transform t0 = SuspensionCarMath.forState(0);
        float[] m0 = t0.svgMatrix();
        near(1f, m0[0], 1e-6f, "state 0 matrix a");
        near(0f, m0[1], 1e-6f, "state 0 matrix b");
        near(0f, m0[2], 1e-6f, "state 0 matrix c");
        near(1f, m0[3], 1e-6f, "state 0 matrix d");
        near(0f, m0[4], 1e-6f, "state 0 matrix e");
        near(0f, m0[5], 1e-6f, "state 0 matrix f");

        // Expected values computed directly from the preview HTML script.
        SuspensionCarMath.Transform t1 = SuspensionCarMath.forState(1);
        near(0.9999723571230047f, t1.cos, 1e-5f, "state 1 cos");
        near(-0.007435387673956263f, t1.sin, 1e-5f, "state 1 sin");
        near(-1.7051081613967998f, t1.tx, 1e-4f, "state 1 tx");
        near(-6.120401581631029f, t1.ty, 1e-4f, "state 1 ty");
        near(182f, t1.mapX(182f, 230f), 1e-2f, "state 1 front axle x pivot");
        near(230f - 7.48f, t1.mapY(182f, 230f), 1e-2f, "state 1 front axle lift");
        near(SuspensionCarMath.FRONT_AXLE_X
                        + SuspensionCarMath.AXLE_DISTANCE_PX * t1.cos,
                t1.mapX(685f, 230f), 1e-2f, "state 1 rear axle x after rotation");
        near(230f - 11.22f, t1.mapY(685f, 230f), 1e-2f, "state 1 rear axle lift");

        SuspensionCarMath.Transform t2 = SuspensionCarMath.forState(2);
        near(-11.730401581631043f, t2.ty, 1e-4f, "state 2 ty");
        SuspensionCarMath.Transform t3 = SuspensionCarMath.forState(3);
        near(-0.01115331274812772f, t3.angleRad, 1e-5f, "state 3 angle");
        near(-2.553888793803972f, t3.tx, 1e-4f, "state 3 tx");
        near(-16.655833729001614f, t3.ty, 1e-4f, "state 3 ty");

        SuspensionCarMath.Transform same = SuspensionCarMath.forComponents(t3.angleRad, t3.tx, t3.ty);
        near(t3.cos, same.cos, 1e-6f, "component cos matches matrix cos");
        near(t3.sin, same.sin, 1e-6f, "component sin matches matrix sin");
        near(t3.tx, same.tx, 0f, "component tx matches matrix tx");
        near(t3.ty, same.ty, 0f, "component ty matches matrix ty");
    }
}
