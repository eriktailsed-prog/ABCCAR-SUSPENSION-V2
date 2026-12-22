package br.eriktails.abccar.watch;

import android.content.Context;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import java.util.List;

import br.eriktails.abccar.watch.core.Diag;

/** Helper for requesting the current phone-to-car connection state. */
public final class WatchRelayClient {

    private WatchRelayClient() {
    }

    private static Context appContext(Context context) {
        Context app = context.getApplicationContext();
        return app != null ? app : context;
    }

    public static String selectPhoneNode(List<Node> nodes) {
        if (nodes == null || nodes.isEmpty()) return null;
        String fallback = null;
        for (Node node : nodes) {
            if (node == null || node.getId() == null || node.getId().isEmpty()) continue;
            if (node.isNearby()) return node.getId();
            if (fallback == null) fallback = node.getId();
        }
        return fallback;
    }

    public static void requestStatus(Context context) {
        if (context == null) return;
        final Context app = appContext(context);
        try {
            Task<List<Node>> task = Wearable.getNodeClient(app).getConnectedNodes();
            task.addOnCompleteListener(t -> {
                if (!t.isSuccessful()) return;
                String nodeId = selectPhoneNode(t.getResult());
                if (nodeId == null) return;
                try {
                    Wearable.getMessageClient(app).sendMessage(
                            nodeId, WatchRelayProtocol.PATH_STATUS_REQUEST,
                            WatchRelayProtocol.encodeStatusRequest());
                } catch (RuntimeException e) {
                    Diag.w(app, "WATCH", "falha ao pedir estado ao celular: " + e.getClass().getSimpleName());
                }
            });
        } catch (RuntimeException e) {
            Diag.w(app, "WATCH", "Wear OS indisponível ao pedir estado: " + e.getClass().getSimpleName());
        }
    }
}
