package br.eriktails.abccar.relay;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;

import br.eriktails.abccar.core.Command;
import br.eriktails.abccar.core.Diag;

/** Receives watch session/command/status messages even when the phone UI is closed. */
public class WatchCommandListenerService extends WearableListenerService {

    @Override
    public void onMessageReceived(MessageEvent event) {
        if (event == null) return;
        String path = event.getPath();
        String nodeId = event.getSourceNodeId();
        String shortNode = nodeId == null ? "-" : (nodeId.length() <= 8 ? nodeId : nodeId.substring(0, 8));
        try {
            if (RelayProtocol.PATH_SESSION.equals(path)) {
                String[] session = RelayProtocol.decodeSession(event.getData());
                if (session == null) return;
                long leaseMs;
                try {
                    leaseMs = Long.parseLong(session[2]);
                } catch (NumberFormatException e) {
                    return;
                }
                if (!RelayProtocol.SESSION_RENEW.equals(session[0])) {
                    Diag.i(this, "WATCH", "sessao=" + session[0] + " client=" + session[1]
                            + " node=" + shortNode);
                }
                RelaySessionManager.onWatchSession(this, nodeId, session[1], session[0], leaseMs);
            } else if (RelayProtocol.PATH_COMMAND.equals(path)) {
                String[] request = RelayProtocol.decodeCommand(event.getData());
                if (request == null) {
                    RelayMessenger.sendResult(this, nodeId, "", false, "Comando inv\u00e1lido.");
                    return;
                }
                if (!RelaySessionManager.hasDemandForNode(nodeId)) {
                    RelayMessenger.sendResult(this, nodeId, request[0], false,
                            "Sess\u00e3o do rel\u00f3gio expirada. Abra o app no rel\u00f3gio.");
                    return;
                }
                final Command command = RelayProtocol.parseSupportedCommand(request[1]);
                if (command == null) {
                    RelayMessenger.sendResult(this, nodeId, request[0], false, "Comando n\u00e3o permitido.");
                    return;
                }
                Diag.i(this, "WATCH", "comando recebido=" + command.name() + " node=" + shortNode);
                RelayCommandExecutor.execute(this, nodeId, request[0], command);
            } else if (RelayProtocol.PATH_STATUS_REQUEST.equals(path)) {
                Diag.i(this, "WATCH", "pedido de estado do rel\u00f3gio node=" + shortNode);
                RelayMessenger.sendStatusToNode(this, nodeId, RelayState.current(this), true);
            }
        } catch (RuntimeException e) {
            Diag.e(this, "WATCH", "erro ao processar mensagem do rel\u00f3gio", e);
        }
    }
}
