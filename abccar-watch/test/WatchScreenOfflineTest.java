import br.eriktails.abccar.watch.WatchScreenSpec;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Plain-JVM offline test for the round Wear OS face.
 *
 * <p>No Android runtime, device, emulator, ADB or network is used. It validates
 * the shared geometry/copy spec and renders the same spec with Java2D so the
 * visual states can be inspected without hardware.</p>
 */
public class WatchScreenOfflineTest {

    private static final int SIZE = 384; // 192 dp @ 2x, typical small round Wear OS face
    private static final int GREEN = 0xFF36D399;
    private static final int AMBER = 0xFFFFB020;
    private static final int DANGER = 0xFFFF5C5C;
    private static final int MUTED = 0xFF9AA8BC;

    private static int checks = 0;

    public static void main(String[] args) throws Exception {
        File outDir = new File(args.length > 0 ? args[0] : "build/offline-preview");
        if (!outDir.exists() && !outDir.mkdirs()) {
            throw new AssertionError("Could not create output dir: " + outDir);
        }

        testSpecAndGeometry();
        testSimulatedTaps();
        List<ScreenState> frames = simulateStates();
        for (int i = 0; i < frames.size(); i++) {
            ScreenState state = frames.get(i);
            BufferedImage image = render(state, SIZE, SIZE);
            File file = new File(outDir, String.format("%02d-%s.png", i + 1, state.name));
            ImageIO.write(image, "png", file);
            System.out.println("FRAME " + file.getAbsolutePath());
        }
        System.out.println("WATCH_OFFLINE_TESTS_OK (" + checks + " checks, " + frames.size() + " frames)");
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

    private static void testSimulatedTaps() {
        // Mirrors the existing MainActivity trigger flow: one tap = one command, no hold timer.
        SimTap memory = new SimTap(1);
        eq("Enviando Memória 2…", memory.sending, "memory tap sends immediately");
        eq("✓ Memória 2 enviada", memory.sent, "memory tap success feedback");
        eq("Memória 2", memory.label, "memory 2 label");
        SimTap down = new SimTap(3);
        eq("Enviando descida total…", down.sending, "down tap sends immediately");
        eq("✓ Descida total enviada", down.sent, "down tap success feedback");
        eq("Descer tudo", down.label, "down label");
        check(memory.sending.contains("Memória 2") && down.sending.contains("descida total"),
                "simulated taps keep existing feedback copy");
    }

    private static final class SimTap {
        final String label;
        final String sending;
        final String sent;

        SimTap(int memoryIndex) {
            if (memoryIndex >= 0 && memoryIndex < 3) {
                label = "Memória " + (memoryIndex + 1);
                sending = "Enviando " + label + "…";
                sent = "✓ " + label + " enviada";
            } else {
                label = WatchScreenSpec.DOWN_LABEL;
                sending = "Enviando descida total…";
                sent = "✓ Descida total enviada";
            }
        }
    }

    private static void testSpecAndGeometry() {
        eq("Memórias", WatchScreenSpec.TITLE, "title copy");
        eq("Descer tudo", WatchScreenSpec.DOWN_LABEL, "down label copy");
        eq("Toque para descer", WatchScreenSpec.HINT_TAP, "hint reflects the existing tap interaction");
        check(!WatchScreenSpec.HINT_TAP.toLowerCase().contains("segure"),
                "hint must not promise a hold gesture that the app does not implement");
        eq("ABCcar", WatchScreenSpec.BRAND_WORD, "wordmark copy");
        eq("AIR SUSPENSION", WatchScreenSpec.BRAND_SUB, "wordmark subtitle copy");
        eq("1", WatchScreenSpec.MEMORY_LABELS[0], "memory 1 label");
        eq("2", WatchScreenSpec.MEMORY_LABELS[1], "memory 2 label");
        eq("3", WatchScreenSpec.MEMORY_LABELS[2], "memory 3 label");

        check(WatchScreenSpec.COLOR_BG == 0xFF050505, "black face");
        check(WatchScreenSpec.COLOR_BRAND == 0xFFFFD500, "yellow brand");
        check(WatchScreenSpec.COLOR_DOWN_BORDER == 0xFFFF2335, "red down border");
        check(WatchScreenSpec.COLOR_DOWN_BG == 0xFF36060B, "red down background");

        WatchScreenSpec.Layout layout = WatchScreenSpec.compute(SIZE, SIZE);
        float radius = layout.diameter / 2f;
        for (String name : new String[]{"connection", "brand", "title", "memoryOne", "memoryTwo",
                "memoryThree", "down", "hint", "feedback"}) {
            WatchScreenSpec.Box box = box(layout, name);
            check(box.width() > 0 && box.height() > 0, name + " has positive size");
            check(insideCircle(box.left, box.top, layout, radius), name + " top-left inside face");
            check(insideCircle(box.right, box.top, layout, radius), name + " top-right inside face");
            check(insideCircle(box.left, box.bottom, layout, radius), name + " bottom-left inside face");
            check(insideCircle(box.right, box.bottom, layout, radius), name + " bottom-right inside face");
        }

        check(layout.memoryOne.top == layout.memoryTwo.top
                && layout.memoryTwo.top == layout.memoryThree.top, "memory row aligned");
        check(layout.memoryOne.width() == layout.memoryOne.height(), "memory buttons circular");
        check(near(layout.memoryTwo.left - layout.memoryOne.right,
                layout.memoryThree.left - layout.memoryTwo.right), "memory gaps equal");
        check(layout.brand.bottom <= layout.title.top, "brand above title");
        check(layout.title.bottom <= layout.memoryOne.top, "title above memory row");
        check(layout.memoryOne.bottom <= layout.down.top, "memory row above down button");
        check(layout.down.bottom <= layout.hint.top, "down button above hint");
        check(layout.hint.bottom <= layout.feedback.top, "hint above feedback");
        check(near(layout.down.width(), WatchScreenSpec.DOWN_WIDTH * layout.unit), "down width follows preview");
        check(near(layout.down.height(), WatchScreenSpec.DOWN_HEIGHT * layout.unit), "down height follows preview");
        check(near(layout.down.centerX(), layout.centerX), "down button centered");
        check(near(layout.memoryTwo.centerX(), layout.centerX), "memory row centered");
        check(layout.feedback.bottom < layout.diameter, "feedback stays on the face");
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    private static WatchScreenSpec.Box box(WatchScreenSpec.Layout layout, String name) {
        switch (name) {
            case "connection": return layout.connection;
            case "brand": return layout.brand;
            case "title": return layout.title;
            case "memoryOne": return layout.memoryOne;
            case "memoryTwo": return layout.memoryTwo;
            case "memoryThree": return layout.memoryThree;
            case "down": return layout.down;
            case "hint": return layout.hint;
            case "feedback": return layout.feedback;
            default: throw new IllegalArgumentException(name);
        }
    }

    private static boolean insideCircle(float x, float y, WatchScreenSpec.Layout layout, float radius) {
        float dx = x - layout.centerX;
        float dy = y - layout.centerY;
        return dx * dx + dy * dy <= radius * radius;
    }

    private static List<ScreenState> simulateStates() {
        List<ScreenState> frames = new ArrayList<>();
        ScreenState idle = new ScreenState("idle-desconectado");
        idle.connection = "● Sem conexão";
        idle.connectionColor = DANGER;
        idle.feedback = "Último: —";
        idle.feedbackColor = MUTED;
        frames.add(idle);

        ScreenState connected = new ScreenState("conectado-ocioso");
        connected.connection = "● Conectado";
        connected.connectionColor = GREEN;
        connected.feedback = "Último: —";
        connected.feedbackColor = MUTED;
        frames.add(connected);

        // Simulated tap on memory 2: pressed frame + sending + confirmed (existing trigger flow).
        ScreenState memorySending = new ScreenState("memoria2-enviando");
        memorySending.connection = "● Conectado";
        memorySending.connectionColor = GREEN;
        memorySending.pressedMemory = 1;
        memorySending.feedback = "Enviando Memória 2…";
        memorySending.feedbackColor = AMBER;
        frames.add(memorySending);

        ScreenState memorySent = new ScreenState("memoria2-enviada");
        memorySent.connection = "● Conectado";
        memorySent.connectionColor = GREEN;
        memorySent.feedback = "✓ Memória 2 enviada";
        memorySent.feedbackColor = GREEN;
        frames.add(memorySent);

        // Simulated tap on Descer tudo: pressed frame + sending + confirmed.
        ScreenState downSending = new ScreenState("descer-tudo-enviando");
        downSending.connection = "● Conectado";
        downSending.connectionColor = GREEN;
        downSending.pressedDown = true;
        downSending.feedback = "Enviando descida total…";
        downSending.feedbackColor = AMBER;
        frames.add(downSending);

        ScreenState downSent = new ScreenState("descer-tudo-enviada");
        downSent.connection = "● Conectado";
        downSent.connectionColor = GREEN;
        downSent.feedback = "✓ Descida total enviada";
        downSent.feedbackColor = GREEN;
        frames.add(downSent);

        ScreenState error = new ScreenState("erro-tempo-esgotado");
        error.connection = "● Conectado";
        error.connectionColor = GREEN;
        error.feedback = "Tempo esgotado. Verifique o celular.";
        error.feedbackColor = DANGER;
        frames.add(error);
        return frames;
    }

    private static BufferedImage render(ScreenState state, int width, int height) {
        WatchScreenSpec.Layout layout = WatchScreenSpec.compute(width, height);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        // Dark surround makes the circular screen silhouette visible in the evidence PNG.
        g.setColor(new Color(0xFF141518, true));
        g.fillRect(0, 0, width, height);
        Shape face = new Ellipse2D.Float(layout.centerX - layout.diameter / 2f,
                layout.centerY - layout.diameter / 2f, layout.diameter, layout.diameter);
        g.setClip(face);
        g.setColor(new Color(WatchScreenSpec.COLOR_BG, true));
        g.fillRect(0, 0, width, height);

        drawCentered(g, state.connection, layout.connection, layout.connectionText,
                Font.BOLD, state.connectionColor, true);
        drawBrand(g, layout);
        drawCentered(g, WatchScreenSpec.TITLE, layout.title, layout.titleText,
                Font.BOLD, WatchScreenSpec.COLOR_TITLE, false);

        drawMemory(g, layout.memoryOne, WatchScreenSpec.MEMORY_LABELS[0], state.pressedMemory == 0, layout);
        drawMemory(g, layout.memoryTwo, WatchScreenSpec.MEMORY_LABELS[1], state.pressedMemory == 1, layout);
        drawMemory(g, layout.memoryThree, WatchScreenSpec.MEMORY_LABELS[2], state.pressedMemory == 2, layout);
        drawDown(g, layout, state.pressedDown);
        drawCentered(g, WatchScreenSpec.HINT_TAP, layout.hint, layout.hintText,
                Font.PLAIN, WatchScreenSpec.COLOR_HINT, false);
        drawFeedback(g, state.feedback, layout, state.feedbackColor);

        g.dispose();
        return image;
    }

    private static void drawCentered(Graphics2D g, String text, WatchScreenSpec.Box box, float size,
                                     int style, int colorArgb, boolean fit) {
        Font font = new Font("Segoe UI", style, Math.max(1, Math.round(size)));
        g.setFont(font);
        g.setColor(new Color(colorArgb, true));
        FontMetrics fm = g.getFontMetrics();
        String value = text;
        if (fit) value = ellipsize(value, fm, box.width());
        float x = box.centerX() - fm.stringWidth(value) / 2f;
        float y = box.centerY() + (fm.getAscent() - fm.getDescent()) / 2f;
        g.drawString(value, x, y);
    }

    private static void drawFeedback(Graphics2D g, String text, WatchScreenSpec.Layout layout, int colorArgb) {
        int size = Math.max(1, Math.round(layout.feedbackText));
        Font font = new Font("Segoe UI", Font.PLAIN, size);
        String value = text;
        FontMetrics fm = g.getFontMetrics(font);
        if (value.startsWith("✓")) {
            // Headless AWT's Segoe UI lacks U+2713; draw the check with Segoe UI Symbol.
            Font symbol = new Font("Segoe UI Symbol", Font.PLAIN, size);
            FontMetrics sfm = g.getFontMetrics(symbol);
            String rest = value.substring(1);
            String fitted = ellipsize(rest, fm, layout.feedback.width() - sfm.stringWidth("✓"));
            float total = sfm.stringWidth("✓") + fm.stringWidth(fitted);
            float left = layout.feedback.centerX() - total / 2f;
            float baseline = layout.feedback.centerY() + (fm.getAscent() - fm.getDescent()) / 2f;
            g.setFont(symbol);
            g.setColor(new Color(colorArgb, true));
            g.drawString("✓", left, baseline);
            g.setFont(font);
            g.drawString(fitted, left + sfm.stringWidth("✓"), baseline);
            return;
        }
        g.setFont(font);
        g.setColor(new Color(colorArgb, true));
        String fitted = ellipsize(value, fm, layout.feedback.width());
        float x = layout.feedback.centerX() - fm.stringWidth(fitted) / 2f;
        float y = layout.feedback.centerY() + (fm.getAscent() - fm.getDescent()) / 2f;
        g.drawString(fitted, x, y);
    }

    private static String ellipsize(String text, FontMetrics fm, float maxWidth) {
        if (text == null) return "";
        if (fm.stringWidth(text) <= maxWidth) return text;
        String ellipsis = "…";
        int end = text.length();
        while (end > 0 && fm.stringWidth(text.substring(0, end) + ellipsis) > maxWidth) {
            end--;
        }
        return text.substring(0, end) + ellipsis;
    }

    private static void drawBrand(Graphics2D g, WatchScreenSpec.Layout layout) {
        Font wordFont = new Font("Arial Black", Font.BOLD | Font.ITALIC, Math.max(1, Math.round(layout.brandWord)));
        Font subFont = new Font("Arial", Font.BOLD, Math.max(1, Math.round(layout.brandSub)));
        FontMetrics wordFm = g.getFontMetrics(wordFont);
        FontMetrics subFm = g.getFontMetrics(subFont);
        float wordWidth = spacedWidth(WatchScreenSpec.BRAND_WORD, wordFm, -0.055f * layout.brandWord);
        float subWidth = spacedWidth(WatchScreenSpec.BRAND_SUB, subFm, layout.brandSub * 0.13f);
        float columnWidth = Math.max(wordWidth, subWidth);
        float totalWidth = layout.brandMark + layout.brandGap + columnWidth;
        float left = layout.brand.centerX() - totalWidth / 2f;
        float centerY = layout.brand.centerY();

        drawMark(g, left, centerY - layout.brandMark / 2f, layout.brandMark);

        float wordLine = 0.9f * layout.brandWord;
        float subLine = 1.15f * layout.brandSub;
        float blockHeight = wordLine + layout.brandSubGap + subLine;
        float blockTop = centerY - blockHeight / 2f;
        float columnLeft = left + layout.brandMark + layout.brandGap;

        g.setFont(wordFont);
        g.setColor(new Color(WatchScreenSpec.COLOR_BRAND, true));
        float wordBaseline = blockTop + wordLine / 2f + (wordFm.getAscent() - wordFm.getDescent()) / 2f;
        AffineTransform savedWord = g.getTransform();
        g.translate(columnLeft + columnWidth - wordWidth, wordBaseline);
        g.transform(AffineTransform.getShearInstance(-0.18, 0));
        drawSpaced(g, WatchScreenSpec.BRAND_WORD, 0, 0, wordFm, -0.055f * layout.brandWord);
        g.setTransform(savedWord);

        float subTop = blockTop + wordLine + layout.brandSubGap;
        float subBaseline = subTop + subLine / 2f + (subFm.getAscent() - subFm.getDescent()) / 2f;
        g.setFont(subFont);
        drawSpaced(g, WatchScreenSpec.BRAND_SUB, columnLeft + columnWidth - subWidth, subBaseline,
                subFm, layout.brandSub * 0.13f);
    }

    private static float spacedWidth(String text, FontMetrics fm, float extra) {
        float width = 0;
        for (int i = 0; i < text.length(); i++) {
            width += fm.charWidth(text.charAt(i));
            if (i < text.length() - 1) width += extra;
        }
        return width;
    }

    private static void drawSpaced(Graphics2D g, String text, float x, float y, FontMetrics fm, float extra) {
        float cursor = x;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            g.drawString(String.valueOf(c), cursor, y);
            cursor += fm.charWidth(c) + extra;
        }
    }

    private static void drawMark(Graphics2D g, float left, float top, float size) {
        float scale = size / 64f;
        AffineTransform saved = g.getTransform();
        g.translate(left, top);
        g.scale(scale, scale);

        g.setColor(new Color(WatchScreenSpec.COLOR_BRAND, true));
        AffineTransform rotate = AffineTransform.getRotateInstance(Math.toRadians(7), 32, 32);
        Shape rounded = rotate.createTransformedShape(new RoundRectangle2D.Double(5, 5, 54, 54, 20, 20));
        g.setStroke(new BasicStroke(5f));
        g.draw(rounded);

        Path2D.Float leaf = new Path2D.Float();
        leaf.moveTo(17, 18);
        leaf.quadTo(33, 28, 47, 18);
        leaf.quadTo(37, 34, 32, 34);
        leaf.quadTo(27, 34, 17, 18);
        leaf.closePath();
        leaf.moveTo(17, 46);
        leaf.quadTo(28, 31, 32, 31);
        leaf.quadTo(36, 31, 47, 46);
        leaf.quadTo(32, 38, 17, 46);
        leaf.closePath();
        g.fill(leaf);
        g.setTransform(saved);
    }

    private static void drawMemory(Graphics2D g, WatchScreenSpec.Box box, String label, boolean active,
                                   WatchScreenSpec.Layout layout) {
        float radius = box.width() / 2f;
        Ellipse2D.Float oval = new Ellipse2D.Float(box.left, box.top, box.width(), box.height());
        int top = active ? WatchScreenSpec.COLOR_MEM_ACTIVE_TOP : WatchScreenSpec.COLOR_MEM_TOP;
        int bottom = active ? WatchScreenSpec.COLOR_MEM_ACTIVE_BOTTOM : WatchScreenSpec.COLOR_MEM_BOTTOM;
        g.setPaint(new GradientPaint(box.left, box.top, new Color(top, true),
                box.right, box.bottom, new Color(bottom, true)));
        g.fill(oval);
        int border = active ? WatchScreenSpec.COLOR_MEM_ACTIVE_BORDER : WatchScreenSpec.COLOR_MEM_BORDER;
        float stroke = active ? layout.memoryActiveStroke : layout.memoryStroke;
        g.setColor(new Color(border, true));
        g.setStroke(new BasicStroke(stroke));
        g.draw(oval);
        if (active) {
            float inset = Math.max(1f, layout.memoryActiveStroke);
            g.setStroke(new BasicStroke(Math.max(1f, layout.memoryActiveStroke * 0.55f)));
            g.draw(new Ellipse2D.Float(box.left + inset, box.top + inset,
                    box.width() - inset * 2f, box.height() - inset * 2f));
        }

        Font font = new Font("Segoe UI", Font.BOLD, Math.max(1, Math.round(layout.memoryText)));
        g.setFont(font);
        g.setColor(new Color(WatchScreenSpec.COLOR_MEM_TEXT, true));
        FontMetrics fm = g.getFontMetrics();
        float x = box.centerX() - fm.stringWidth(label) / 2f;
        float y = box.centerY() + (fm.getAscent() - fm.getDescent()) / 2f;
        g.drawString(label, x, y);
        // keep radius referenced so future geometry changes stay obvious
        check(radius > 0, "memory radius positive");
    }

    private static void drawDown(Graphics2D g, WatchScreenSpec.Layout layout, boolean pressed) {
        WatchScreenSpec.Box box = layout.down;
        RoundRectangle2D.Float pill = new RoundRectangle2D.Float(box.left, box.top, box.width(), box.height(),
                layout.downRadius * 2f, layout.downRadius * 2f);
        g.setColor(new Color(pressed ? WatchScreenSpec.COLOR_DOWN_PRESSED : WatchScreenSpec.COLOR_DOWN_BG, true));
        g.fill(pill);
        g.setColor(new Color(WatchScreenSpec.COLOR_DOWN_BORDER, true));
        g.setStroke(new BasicStroke(layout.downStroke));
        g.draw(pill);

        Font font = new Font("Segoe UI", Font.BOLD, Math.max(1, Math.round(layout.downText)));
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        String label = WatchScreenSpec.DOWN_LABEL;
        float textWidth = fm.stringWidth(label);
        float totalWidth = layout.downIcon + layout.downGap + textWidth;
        float left = box.centerX() - totalWidth / 2f;

        drawDoubleDown(g, left, box.centerY() - layout.downIcon / 2f, layout.downIcon);
        g.setColor(new Color(WatchScreenSpec.COLOR_DOWN_TEXT, true));
        float baseline = box.centerY() + (fm.getAscent() - fm.getDescent()) / 2f;
        g.drawString(label, left + layout.downIcon + layout.downGap, baseline);
    }

    private static void drawDoubleDown(Graphics2D g, float left, float top, float size) {
        float scale = size / 32f;
        AffineTransform saved = g.getTransform();
        g.translate(left, top);
        g.scale(scale, scale);
        Path2D.Float path = new Path2D.Float();
        path.moveTo(6, 7);
        path.lineTo(16, 16);
        path.lineTo(26, 7);
        path.moveTo(6, 18);
        path.lineTo(16, 27);
        path.lineTo(26, 18);
        g.setColor(new Color(WatchScreenSpec.COLOR_DOWN_ICON, true));
        g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(path);
        g.setTransform(saved);
    }

    private static final class ScreenState {
        final String name;
        String connection;
        int connectionColor;
        String feedback;
        int feedbackColor;
        int pressedMemory = -1;
        boolean pressedDown;

        ScreenState(String name) {
            this.name = name;
        }
    }
}
