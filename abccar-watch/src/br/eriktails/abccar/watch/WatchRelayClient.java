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

    private static volatile boolean lastSessionFailureLogged;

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
            Diag.w(app, "WATCH", "Wear OS indispon\u00edvel ao pedir estado: " + e.getClass().getSimpleName());
        }
    }

    /**
     * Sends one session START/RENEW/END message to the paired phone. Messages
     * are never queued: if the phone is unreachable the lease simply expires.
     */
    public static void sendSession(Context context, String action, String clientId, long leaseMs) {
        if (context == null) return;
        final Context app = appContext(context);
        final byte[] payload = WatchRelayProtocol.encodeSession(action, clientId, leaseMs);
        if (payload == null) return;
        try {
            Task<List<Node>> task = Wearable.getNodeClient(app).getConnectedNodes();
            task.addOnCompleteListener(t -> {
                if (!t.isSuccessful()) {
                    noteSessionFailure(app, "falha ao localizar celular");
                    return;
                }
                String nodeId = selectPhoneNode(t.getResult());
                if (nodeId == null) {
                    noteSessionFailure(app, "celular n\u00e3o conectado ao rel\u00f3gio");
                    return;
                }
                try {
                    Wearable.getMessageClient(app)
                            .sendMessage(nodeId, WatchRelayProtocol.PATH_SESSION, payload)
                            .addOnCompleteListener(sendTask -> {
                                if (sendTask.isSuccessful()) {
                                    noteSessionSuccess(app);
                                } else {
                                    noteSessionFailure(app, "envio da sess\u00e3o falhou");
                                }
                            });
                } catch (RuntimeException e) {
                    noteSessionFailure(app, "erro ao enviar sess\u00e3o: " + e.getClass().getSimpleName());
                }
            });
        } catch (RuntimeException e) {
            noteSessionFailure(app, "Wear OS indispon\u00edvel para sess\u00e3o: " + e.getClass().getSimpleName());
        }
    }

    private static synchronized void noteSessionFailure(Context app, String reason) {
        if (lastSessionFailureLogged) return;
        lastSessionFailureLogged = true;
        Diag.w(app, "WATCH", reason);
    }

    private static synchronized void noteSessionSuccess(Context app) {
        if (!lastSessionFailureLogged) return;
        lastSessionFailureLogged = false;
        Diag.i(app, "WATCH", "sess\u00e3o do rel\u00f3gio restabelecida com o celular");
    }
}
