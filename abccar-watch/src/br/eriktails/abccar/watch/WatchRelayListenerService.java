package br.eriktails.abccar.watch;

import android.content.Intent;

import androidx.wear.tiles.TileService;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;

import br.eriktails.abccar.watch.core.Diag;

/** Receives phone connection-state pushes from the Wear OS Data Layer. */
public class WatchRelayListenerService extends WearableListenerService {

    public static final String ACTION_STATE_CHANGED = "br.eriktails.abccar.watch.STATE_CHANGED";

    @Override
    public void onMessageReceived(MessageEvent event) {
        if (event == null) return;
        try {
            if (WatchRelayProtocol.PATH_STATUS.equals(event.getPath())) {
                String state = WatchRelayProtocol.decodeStatus(event.getData());
                if (state == null) return;
                // Ignore identical pushes: avoids wakeups/broadcasts when the phone repeats state.
                if (!WatchState.setRelayState(this, state)) return;
                Diag.i(this, "WATCH", "estado do celular=" + state);
                Intent changed = new Intent(ACTION_STATE_CHANGED);
                changed.setPackage(getPackageName());
                sendBroadcast(changed);
                if (WatchSessionClient.isActive(this, WatchSessionClient.CLIENT_TILE)) {
                    try {
                        TileService.getUpdater(this).requestUpdate(WatchTileService.class);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        } catch (RuntimeException e) {
            Diag.e(this, "WATCH", "erro ao receber estado do celular", e);
        }
    }
}
