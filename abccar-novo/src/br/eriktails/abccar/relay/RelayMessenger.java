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
                            Diag.w(app, "WATCH", "falha ao responder ao relógio node=" + shortNode(nodeId));
                        }
                    });
        } catch (RuntimeException e) {
            Diag.w(app, "WATCH", "erro ao responder ao relógio: " + e.getClass().getSimpleName());
        }
    }

    public static void sendStatusToNode(Context context, String nodeId) {
        if (context == null || nodeId == null || nodeId.trim().isEmpty()) return;
        final Context app = appContext(context);
        try {
            byte[] payload = RelayProtocol.encodeStatus(RelayState.current(app));
            Wearable.getMessageClient(app)
                    .sendMessage(nodeId, RelayProtocol.PATH_STATUS, payload);
        } catch (RuntimeException e) {
            Diag.w(app, "WATCH", "erro ao enviar estado ao relógio: " + e.getClass().getSimpleName());
        }
    }

    /** Pushes the phone connection state to all connected Wear OS nodes. */
    public static void broadcastStatus(Context context) {
        if (context == null) return;
        final Context app = appContext(context);
        try {
            Task<List<Node>> task = Wearable.getNodeClient(app).getConnectedNodes();
            task.addOnCompleteListener(t -> {
                if (!t.isSuccessful()) {
                    return;
                }
                List<Node> nodes = t.getResult();
                if (nodes == null || nodes.isEmpty()) {
                    return;
                }
                for (Node node : nodes) {
                    if (node != null && node.getId() != null && !node.getId().isEmpty()) {
                        sendStatusToNode(app, node.getId());
                    }
                }
            });
        } catch (RuntimeException e) {
            Diag.w(app, "WATCH", "erro ao listar nós do relógio: " + e.getClass().getSimpleName());
        }
    }

    public static MessageClient messageClient(Context context) {
        return Wearable.getMessageClient(appContext(context));
    }
}
