package br.eriktails.abccar.watch;

import androidx.concurrent.futures.ResolvableFuture;
import androidx.wear.protolayout.ActionBuilders;
import androidx.wear.protolayout.ColorBuilders;
import androidx.wear.protolayout.DimensionBuilders;
import androidx.wear.protolayout.LayoutElementBuilders;
import androidx.wear.protolayout.ModifiersBuilders;
import androidx.wear.protolayout.StateBuilders;
import androidx.wear.protolayout.TimelineBuilders;
import androidx.wear.tiles.EventBuilders;
import androidx.wear.tiles.RequestBuilders;
import androidx.wear.tiles.ResourceBuilders;
import androidx.wear.tiles.TileBuilders;
import androidx.wear.tiles.TileService;

import com.google.common.util.concurrent.ListenableFuture;

import br.eriktails.abccar.watch.core.Command;
import br.eriktails.abccar.watch.core.Diag;

/** Wear OS Tile: connection status, last feedback, memory 1..3 and full down. */
public class WatchTileService extends TileService {

    private static final String RESOURCES_VERSION = "1";
    private static final int BG = 0xFF0E1420;
    private static final int BUTTON_BG = 0xFF213148;
    private static final int DANGER_BG = 0xFF4A1F26;
    private static final int TEXT = 0xFFF2F6FC;
    private static final int DANGER = 0xFFFF5C5C;
    private static final int GREEN = 0xFF36D399;
    private static final int AMBER = 0xFFFFB020;
    private static final int MUTED = 0xFF9AA8BC;

    private static final String ID_MEM1 = "mem1";
    private static final String ID_MEM2 = "mem2";
    private static final String ID_MEM3 = "mem3";
    private static final String ID_DOWN = "down";

    @Override
    protected void onTileEnterEvent(EventBuilders.TileEnterEvent event) {
        super.onTileEnterEvent(event);
        // Only a visible tile holds a lease; leaving sends END immediately.
        WatchSessionClient.acquire(getApplicationContext(), WatchSessionClient.CLIENT_TILE);
    }

    @Override
    protected void onTileLeaveEvent(EventBuilders.TileLeaveEvent event) {
        super.onTileLeaveEvent(event);
        WatchSessionClient.release(getApplicationContext(), WatchSessionClient.CLIENT_TILE);
    }

    @Override
    protected ListenableFuture<TileBuilders.Tile> onTileRequest(RequestBuilders.TileRequest request) {
        final ResolvableFuture<TileBuilders.Tile> future = ResolvableFuture.create();
        String clickId = null;
        if (request != null && request.getCurrentState() != null) {
            clickId = request.getCurrentState().getLastClickableId();
        }
        Diag.i(this, "TILE", "onTileRequest click=" + (clickId == null || clickId.isEmpty() ? "-" : clickId));
        final Command command = commandForClick(clickId);
        if (command == null) {
            future.set(buildTile());
            return future;
        }
        if (!WatchSessionClient.isActive(this, WatchSessionClient.CLIENT_TILE)) {
            WatchSessionClient.acquire(getApplicationContext(), WatchSessionClient.CLIENT_TILE);
        }
        if (!WatchState.STATE_READY.equals(WatchState.getRelayState(this))) {
            // Explicit tap while not READY: never queue or send a movement command.
            Diag.i(this, "TILE", "toque ignorado ate READY cmd=" + command.name());
            future.set(buildTile());
            return future;
        }
        WatchCommandRunner.run(getApplicationContext(), command, command == Command.FULL_DOWN,
                new WatchCommandRunner.Callback() {
                    @Override
                    public void onSent() {
                        future.set(buildTile());
                    }

                    @Override
                    public void onFailed(String message) {
                        future.set(buildTile());
                    }
                });
        return future;
    }

    @Override
    protected ListenableFuture<ResourceBuilders.Resources> onResourcesRequest(
            RequestBuilders.ResourcesRequest request) {
        ResourceBuilders.Resources resources = new ResourceBuilders.Resources.Builder()
                .setVersion(RESOURCES_VERSION)
                .build();
        ResolvableFuture<ResourceBuilders.Resources> future = ResolvableFuture.create();
        future.set(resources);
        return future;
    }

    private static Command commandForClick(String clickId) {
        if (ID_MEM1.equals(clickId)) return Command.MEMORY_ONE;
        if (ID_MEM2.equals(clickId)) return Command.MEMORY_TWO;
        if (ID_MEM3.equals(clickId)) return Command.MEMORY_THREE;
        if (ID_DOWN.equals(clickId)) return Command.FULL_DOWN;
        return null;
    }

    private TileBuilders.Tile buildTile() {
        String[] status = connectionStatus();
        String feedback = WatchState.getFeedback(this);
        int feedbackColor = WatchState.getFeedbackColor(this);

        LayoutElementBuilders.Text statusText = text(status[0], 11.5f, status.length > 1 ? Integer.parseInt(status[1]) : MUTED, true);
        LayoutElementBuilders.Text feedbackText = text(feedback, 10f, feedbackColor, false);

        LayoutElementBuilders.Text t1 = text("1", 22f, TEXT, true);
        LayoutElementBuilders.Text t2 = text("2", 22f, TEXT, true);
        LayoutElementBuilders.Text t3 = text("3", 22f, TEXT, true);
        LayoutElementBuilders.Text tDown = text("Descer tudo", 14.5f, DANGER, true);

        LayoutElementBuilders.Row row = new LayoutElementBuilders.Row.Builder()
                .setWidth(DimensionBuilders.expand())
                .setHeight(DimensionBuilders.dp(54f))
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .addContent(button(ID_MEM1, t1, BUTTON_BG, DimensionBuilders.weight(1f), 54f, 14f))
                .addContent(spacer(5f))
                .addContent(button(ID_MEM2, t2, BUTTON_BG, DimensionBuilders.weight(1f), 54f, 14f))
                .addContent(spacer(5f))
                .addContent(button(ID_MEM3, t3, BUTTON_BG, DimensionBuilders.weight(1f), 54f, 14f))
                .build();

        LayoutElementBuilders.Box down = new LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.expand())
                .setHeight(DimensionBuilders.dp(40f))
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .setModifiers(cardModifiers(ID_DOWN, DANGER_BG, 14f))
                .addContent(tDown)
                .build();

        LayoutElementBuilders.Column root = new LayoutElementBuilders.Column.Builder()
                .setWidth(DimensionBuilders.expand())
                .setHeight(DimensionBuilders.expand())
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .setModifiers(new ModifiersBuilders.Modifiers.Builder()
                        .setBackground(new ModifiersBuilders.Background.Builder()
                                .setColor(ColorBuilders.argb(BG))
                                .build())
                        .setPadding(new ModifiersBuilders.Padding.Builder()
                                .setStart(DimensionBuilders.dp(22f))
                                .setEnd(DimensionBuilders.dp(22f))
                                .setTop(DimensionBuilders.dp(28f))
                                .setBottom(DimensionBuilders.dp(26f))
                                .build())
                        .build())
                .addContent(statusText)
                .addContent(vSpacer(2f))
                .addContent(feedbackText)
                .addContent(vSpacer(4f))
                .addContent(row)
                .addContent(vSpacer(4f))
                .addContent(down)
                .build();

        return new TileBuilders.Tile.Builder()
                .setResourcesVersion(RESOURCES_VERSION)
                // Estado sempre limpo: evita que um lastClickableId antigo seja reexecutado
                // em atualizações/reaberturas do Tile sem um novo toque do usuário.
                .setState(new StateBuilders.State.Builder().build())
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(root))
                .build();
    }

    /** Returns {text, argbColor} for the active session or coherent idle state. */
    private String[] connectionStatus() {
        if (!WatchSessionClient.isActive(this, WatchSessionClient.CLIENT_TILE)) {
            return new String[]{
                    WatchState.labelFor(WatchState.STATE_IDLE),
                    String.valueOf(WatchState.colorFor(WatchState.STATE_IDLE))
            };
        }
        return new String[]{
                WatchState.stateLabel(this),
                String.valueOf(WatchState.stateColor(this))
        };
    }

    private LayoutElementBuilders.Box button(String clickId, LayoutElementBuilders.Text content,
                                             int bgColor, DimensionBuilders.ContainerDimension width,
                                             float heightDp, float cornerDp) {
        return new LayoutElementBuilders.Box.Builder()
                .setWidth(width)
                .setHeight(DimensionBuilders.dp(heightDp))
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .setModifiers(cardModifiers(clickId, bgColor, cornerDp))
                .addContent(content)
                .build();
    }

    private ModifiersBuilders.Modifiers cardModifiers(String clickId, int bgColor, float cornerDp) {
        ModifiersBuilders.Clickable clickable = new ModifiersBuilders.Clickable.Builder()
                .setId(clickId)
                .setOnClick(new ActionBuilders.LoadAction.Builder().build())
                .build();
        return new ModifiersBuilders.Modifiers.Builder()
                .setClickable(clickable)
                .setBackground(new ModifiersBuilders.Background.Builder()
                        .setColor(ColorBuilders.argb(bgColor))
                        .setCorner(new ModifiersBuilders.Corner.Builder()
                                .setRadius(DimensionBuilders.dp(cornerDp))
                                .build())
                        .build())
                .build();
    }

    private LayoutElementBuilders.Spacer spacer(float sizeDp) {
        return new LayoutElementBuilders.Spacer.Builder()
                .setWidth(DimensionBuilders.dp(sizeDp))
                .setHeight(DimensionBuilders.dp(sizeDp))
                .build();
    }

    private LayoutElementBuilders.Spacer vSpacer(float heightDp) {
        return new LayoutElementBuilders.Spacer.Builder()
                .setWidth(DimensionBuilders.dp(1f))
                .setHeight(DimensionBuilders.dp(heightDp))
                .build();
    }

    private LayoutElementBuilders.Text text(String value, float sizeSp, int color, boolean bold) {
        LayoutElementBuilders.FontStyle style = new LayoutElementBuilders.FontStyle.Builder()
                .setSize(DimensionBuilders.sp(sizeSp))
                .setColor(ColorBuilders.argb(color))
                .setWeight(bold ? LayoutElementBuilders.FONT_WEIGHT_BOLD : LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                .build();
        return new LayoutElementBuilders.Text.Builder()
                .setText(value)
                .setFontStyle(style)
                .setMaxLines(1)
                .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END)
                .build();
    }
}
