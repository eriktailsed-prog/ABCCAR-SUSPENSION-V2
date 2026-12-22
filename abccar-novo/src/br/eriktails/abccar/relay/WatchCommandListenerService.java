package br.eriktails.abccar.relay;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;

import br.eriktails.abccar.core.Command;
import br.eriktails.abccar.core.Diag;

/** Receives watch commands/status requests even when the phone UI is not open. */
public class WatchCommandListenerService extends WearableListenerService {

    @Override
    public void onMessageReceived(MessageEvent event) {
        if (event == null) return;
        String path = event.getPath();
        String nodeId = event.getSourceNodeId();
        String shortNode = nodeId == null ? "-" : (nodeId.length() <= 8 ? nodeId : nodeId.substring(0, 8));
        try {
            if (RelayProtocol.PATH_COMMAND.equals(path)) {
                String[] request = RelayProtocol.decodeCommand(event.getData());
                if (request == null) {
                    RelayMessenger.sendResult(this, nodeId, "", false, "Comando inválido.");
                    return;
                }
                final Command command = RelayProtocol.parseSupportedCommand(request[1]);
                if (command == null) {
                    RelayMessenger.sendResult(this, nodeId, request[0], false, "Comando não permitido.");
                    return;
                }
                Diag.i(this, "WATCH", "comando recebido=" + command.name() + " node=" + shortNode);
                RelayCommandExecutor.execute(this, nodeId, request[0], command);
            } else if (RelayProtocol.PATH_STATUS_REQUEST.equals(path)) {
                Diag.i(this, "WATCH", "pedido de estado do relógio node=" + shortNode);
                RelayMessenger.sendStatusToNode(this, nodeId);
            }
        } catch (RuntimeException e) {
            Diag.e(this, "WATCH", "erro ao processar mensagem do relógio", e);
        }
    }
}
