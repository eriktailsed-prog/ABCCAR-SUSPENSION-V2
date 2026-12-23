package br.eriktails.abccar.relay;

import android.content.Context;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import java.util.List;

import br.eriktails.abccar.core.Diag;

/** Sends result/status messages over the Wear OS Data Layer. */
public final class RelayMessenger {

    private static final RelayStatusCoalescer COALESCER = new RelayStatusCoalescer();

    private RelayMessenger() {
    }

    private static Context appContext(Context context) {
        Context app = context.getApplicationContext();
        return app != null ? app : context;
    }

    private static String shortNode(String nodeId) {
        if (nodeId == null) return "-";
        return nodeId.length() <= 8 ? nodeId : nodeId.substring(0, 8);
    }

    public static void clearStatusDedup(String nodeId) {
        COALESCER.clear(nodeId);
    }

    public static void clearAllStatusDedup() {
        COALESCER.clearAll();
    }

    public static void sendResult(Context context, String nodeId, String requestId,
                                  boolean ok, String message) {
        if (context == null || nodeId == null || nodeId.trim().isEmpty()) return;
        final Context app = appContext(context);
        final byte[] payload = RelayProtocol.encodeResult(requestId, ok, message);
        if (payload == null) return;
        try {
            Wearable.getMessageClient(app)
                    .sendMessage(nodeId, RelayProtocol.PATH_RESULT, payload)
                    .addOnCompleteListener(task -> {
                        if (!task.isSuccessful()) {
                            Diag.w(app, "WATCH", "falha ao responder ao rel\u00f3gio node=" + shortNode(nodeId));
                        }
                    });
        } catch (RuntimeException e) {
            Diag.w(app, "WATCH", "erro ao responder ao rel\u00f3gio: " + e.getClass().getSimpleName());
        }
    }

    public static void sendStatusToNode(Context context, String nodeId) {
        if (context == null) return;
        Context app = appContext(context);
        sendStatusToNode(app, nodeId, RelayState.current(app), true);
    }

    /**
     * Sends one status to the given node. Unless {@code force} is true, identical
     * states already sent to that node are suppressed.
     */
    public static void sendStatusToNode(Context context, String nodeId, String state, boolean force) {
        if (context == null || nodeId == null || nodeId.trim().isEmpty()) return;
        final Context app = appContext(context);
        String normalized = RelayStatusCoalescer.normalize(state);
        if (force) {
            COALESCER.clear(nodeId);
        }
        if (!COALESCER.shouldSend(nodeId, normalized)) {
            return;
        }
        try {
            byte[] payload = RelayProtocol.encodeStatus(normalized);
            Wearable.getMessageClient(app)
                    .sendMessage(nodeId, RelayProtocol.PATH_STATUS, payload)
                    .addOnCompleteListener(task -> {
                        if (!task.isSuccessful()) {
                            COALESCER.clear(nodeId);
                            Diag.w(app, "WATCH", "falha ao enviar estado node=" + shortNode(nodeId));
                        }
                    });
        } catch (RuntimeException e) {
            COALESCER.clear(nodeId);
            Diag.w(app, "WATCH", "erro ao enviar estado ao rel\u00f3gio: " + e.getClass().getSimpleName());
        }
    }

    /** Pushes a normalized status to every connected Wear OS node, deduplicated per node. */
    public static void publishStatus(Context context, String state) {
        broadcast(context, state);
    }

    /** Legacy helper used by callers that do not have a specific state. */
    public static void broadcastStatus(Context context) {
        if (context == null) return;
        broadcast(appContext(context), RelayState.current(appContext(context)));
    }

    private static void broadcast(Context context, String state) {
        if (context == null) return;
        final Context app = appContext(context);
        final String normalized = RelayStatusCoalescer.normalize(state);
        try {
            Task<List<Node>> task = Wearable.getNodeClient(app).getConnectedNodes();
            task.addOnCompleteListener(t -> {
                if (!t.isSuccessful()) return;
                List<Node> nodes = t.getResult();
                if (nodes == null || nodes.isEmpty()) return;
                for (Node node : nodes) {
                    if (node != null && node.getId() != null && !node.getId().isEmpty()) {
                        sendStatusToNode(app, node.getId(), normalized, false);
                    }
                }
            });
        } catch (RuntimeException e) {
            Diag.w(app, "WATCH", "erro ao listar n\u00f3s do rel\u00f3gio: " + e.getClass().getSimpleName());
        }
    }

    public static MessageClient messageClient(Context context) {
        return Wearable.getMessageClient(appContext(context));
    }
}
