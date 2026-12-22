package br.eriktails.abccar.voice;

import android.app.appfunctions.AppFunctionException;
import android.app.appfunctions.AppFunctionService;
import android.app.appfunctions.ExecuteAppFunctionRequest;
import android.app.appfunctions.ExecuteAppFunctionResponse;
import android.app.appsearch.GenericDocument;
import android.content.pm.SigningInfo;
import android.os.CancellationSignal;
import android.os.OutcomeReceiver;

import java.util.Set;

import br.eriktails.abccar.ble.BleManager;
import br.eriktails.abccar.core.Command;
import br.eriktails.abccar.core.Diag;
import br.eriktails.abccar.core.Prefs;
import br.eriktails.abccar.core.Protocol;

/**
 * Android AppFunctions exposed to system intelligence agents such as Gemini.
 * The service only forwards whitelisted voice commands when the phone app is
 * already connected to the module; it never scans, connects or auto-sends.
 */
public class AbcCarAppFunctionService extends AppFunctionService {

    private static final String SERVICE_ID = "br.eriktails.abccar.voice.AbcCarAppFunctionService#";
    private static final String FN_STATUS = "consultarStatus";
    private static final String FN_MEMORY = "acionarMemoria";
    private static final String FN_FULL_DOWN = "descerTudo";

    @Override
    public void onExecuteFunction(ExecuteAppFunctionRequest request, String callingPackage,
                                  SigningInfo callingPackageSigningInfo,
                                  CancellationSignal cancellationSignal,
                                  OutcomeReceiver<ExecuteAppFunctionResponse, AppFunctionException> callback) {
        if (callback == null) return;
        String fn = resolveFunctionName(request);
        Diag.i(this, "VOICE", "appfunction recebida=" + fn);
        try {
            if (request != null) {
                GenericDocument p = request.getParameters();
                if (p != null) {
                    StringBuilder names = new StringBuilder();
                    try {
                        Set<String> ps = p.getPropertyNames();
                        if (ps != null) {
                            for (String name : ps) {
                                Object value = p.getProperty(name);
                                if (names.length() > 0) names.append(", ");
                                names.append(name).append('=')
                                        .append(value == null ? "null" : value.getClass().getSimpleName());
                            }
                        }
                    } catch (RuntimeException ignored) {
                    }
                    Diag.i(this, "VOICE", "parametros props=" + names);
                }
                if (request.getExtras() != null) {
                    Diag.i(this, "VOICE", "parametros extras keys=" + request.getExtras().keySet());
                }
            }
            if (cancellationSignal != null && cancellationSignal.isCanceled()) {
                callback.onError(new AppFunctionException(AppFunctionException.ERROR_CANCELLED,
                        "Operação cancelada."));
                return;
            }
            if (fn == null) {
                callback.onError(new AppFunctionException(AppFunctionException.ERROR_FUNCTION_NOT_FOUND,
                        "Função de voz desconhecida."));
                return;
            }
            switch (fn) {
                case FN_STATUS:
                    callback.onResult(textResponse(buildStatusText()));
                    return;
                case FN_MEMORY: {
                    Integer numero = extractInt(request != null ? request.getParameters() : null, "numero");
                    if (numero == null) {
                        throw new AppFunctionException(AppFunctionException.ERROR_INVALID_ARGUMENT,
                                "Informe o número da memória: 1, 2 ou 3.");
                    }
                    Command command = VoiceCommand.memoryCommand(numero);
                    if (command == null) {
                        throw new AppFunctionException(AppFunctionException.ERROR_INVALID_ARGUMENT,
                                "Número de memória inválido. Use 1, 2 ou 3.");
                    }
                    String result = executeVehicleCommand(command);
                    callback.onResult(textResponse(result));
                    return;
                }
                case FN_FULL_DOWN: {
                    Boolean confirmar = extractBoolean(request != null ? request.getParameters() : null, "confirmar");
                    if (!Boolean.TRUE.equals(confirmar)) {
                        throw new AppFunctionException(AppFunctionException.ERROR_INVALID_ARGUMENT,
                                "Descer tudo exige confirmação explícita (confirmar=true). Nenhum comando foi enviado.");
                    }
                    String result = executeVehicleCommand(Command.FULL_DOWN);
                    callback.onResult(textResponse(result));
                    return;
                }
                default:
                    callback.onError(new AppFunctionException(AppFunctionException.ERROR_FUNCTION_NOT_FOUND,
                            "Função de voz desconhecida."));
            }
        } catch (AppFunctionException e) {
            Diag.w(this, "VOICE", "appfunction erro=" + e.getErrorCode() + " " + e.getErrorMessage());
            callback.onError(e);
        } catch (RuntimeException e) {
            Diag.e(this, "VOICE", "appfunction falha inesperada", e);
            callback.onError(new AppFunctionException(AppFunctionException.ERROR_APP_UNKNOWN_ERROR,
                    "Falha interna no ABC Car+."));
        }
    }

    private static String resolveFunctionName(ExecuteAppFunctionRequest request) {
        if (request == null) return null;
        String id = request.getFunctionIdentifier();
        if (id == null) return null;
        String trimmed = id.trim();
        int hash = trimmed.lastIndexOf('#');
        if (hash >= 0 && hash < trimmed.length() - 1) {
            String method = trimmed.substring(hash + 1);
            if (FN_STATUS.equals(method) || FN_MEMORY.equals(method) || FN_FULL_DOWN.equals(method)) {
                return method;
            }
        }
        if (trimmed.endsWith(SERVICE_ID + FN_STATUS)) return FN_STATUS;
        if (trimmed.endsWith(SERVICE_ID + FN_MEMORY)) return FN_MEMORY;
        if (trimmed.endsWith(SERVICE_ID + FN_FULL_DOWN)) return FN_FULL_DOWN;
        if (trimmed.startsWith(SERVICE_ID)) return trimmed.substring(SERVICE_ID.length());
        return null;
    }

    private String buildStatusText() {
        BleManager ble = BleManager.getInstance(this);
        Prefs prefs = Prefs.get(this);
        boolean ready = ble.isReady();
        boolean configured = prefs.getDeviceAddress() != null && !prefs.getDeviceAddress().trim().isEmpty();
        String selectedMemory;
        int last = prefs.getLastMemorySelected();
        if (last == Command.MEMORY_ONE.value()) selectedMemory = "1";
        else if (last == Command.MEMORY_TWO.value()) selectedMemory = "2";
        else if (last == Command.MEMORY_THREE.value()) selectedMemory = "3";
        else selectedMemory = "nenhuma";
        return "ABC Car+: conectado ao módulo=" + (ready ? "sim" : "não")
                + "; estado=" + ble.getState()
                + "; módulo configurado=" + (configured ? "sim" : "não")
                + "; permissão Bluetooth=" + (ble.hasRequiredPermissions(this) ? "ok" : "faltando")
                + "; Bluetooth ligado=" + (ble.isBluetoothEnabled() ? "sim" : "não")
                + "; tipo de controle=" + prefs.getControlType()
                + "; memória selecionada=" + selectedMemory
                + "; ajuste automático=" + (prefs.isAutoEnabled() ? "ligado" : "desligado")
                + "; modo pulso=" + (prefs.isPulseEnabled() ? "ligado" : "desligado")
                + ". Comandos de voz só são enviados se o estado for READY.";
    }

    private String executeVehicleCommand(Command command) throws AppFunctionException {
        if (!VoiceCommand.isSupported(command)) {
            throw new AppFunctionException(AppFunctionException.ERROR_INVALID_ARGUMENT,
                    "Comando de voz não permitido.");
        }
        BleManager ble = BleManager.getInstance(this);
        Prefs prefs = Prefs.get(this);
        if (!ble.hasRequiredPermissions(this)) {
            throw new AppFunctionException(AppFunctionException.ERROR_DENIED,
                    "Permita o Bluetooth no ABC Car+ e conecte ao módulo primeiro. Nenhum comando foi enviado.");
        }
        if (!ble.isBluetoothEnabled()) {
            throw new AppFunctionException(AppFunctionException.ERROR_INVALID_ARGUMENT,
                    "O Bluetooth está desligado no celular. Nenhum comando foi enviado.");
        }
        if (!ble.isReady()) {
            throw new AppFunctionException(AppFunctionException.ERROR_INVALID_ARGUMENT,
                    "O ABC Car+ não está conectado ao módulo. Abra o app e conecte primeiro; nenhum comando foi enviado.");
        }
        boolean ok;
        try {
            ok = ble.write(Protocol.commandFrame(prefs.getDeviceIdentifier(), command));
        } catch (RuntimeException e) {
            ok = false;
        }
        Diag.i(this, "VOICE", "comando=" + command.name() + " origem=appfunction ok=" + ok);
        if (!ok) {
            throw new AppFunctionException(AppFunctionException.ERROR_APP_UNKNOWN_ERROR,
                    "Falha ao enviar o comando ao módulo.");
        }
        if (command.isMemoryCommand()) {
            prefs.setLastMemorySelected((int) command.value());
        }
        String label = VoiceCommand.label(command);
        return command == Command.FULL_DOWN
                ? "Descida total enviada."
                : label + " acionada.";
    }

    private static ExecuteAppFunctionResponse textResponse(String value) {
        String safe = value != null ? value : "";
        GenericDocument doc = new GenericDocument.Builder<>("appfunctions", "unused", "AbcCarVoiceResult")
                .setPropertyString(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE, safe)
                .build();
        return new ExecuteAppFunctionResponse(doc);
    }

    private static Integer extractInt(GenericDocument doc, String key) {
        Object value = firstElement(findProperty(doc, key, 0));
        if (value instanceof Number) return ((Number) value).intValue();
        if (value instanceof String) {
            try {
                return Integer.parseInt(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static Boolean extractBoolean(GenericDocument doc, String key) {
        Object value = firstElement(findProperty(doc, key, 0));
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) return ((Number) value).longValue() != 0L;
        if (value instanceof String) {
            String s = ((String) value).trim();
            if ("true".equalsIgnoreCase(s) || "1".equals(s)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(s) || "0".equals(s)) return Boolean.FALSE;
        }
        return null;
    }

    /** GenericDocument stores even scalar properties as arrays (e.g. long[] for an Int parameter). */
    private static Object firstElement(Object value) {
        if (value instanceof long[]) {
            long[] a = (long[]) value;
            return a.length > 0 ? Long.valueOf(a[0]) : null;
        }
        if (value instanceof int[]) {
            int[] a = (int[]) value;
            return a.length > 0 ? Integer.valueOf(a[0]) : null;
        }
        if (value instanceof double[]) {
            double[] a = (double[]) value;
            return a.length > 0 ? Double.valueOf(a[0]) : null;
        }
        if (value instanceof float[]) {
            float[] a = (float[]) value;
            return a.length > 0 ? Float.valueOf(a[0]) : null;
        }
        if (value instanceof boolean[]) {
            boolean[] a = (boolean[]) value;
            return a.length > 0 ? Boolean.valueOf(a[0]) : null;
        }
        if (value instanceof String[]) {
            String[] a = (String[]) value;
            return a.length > 0 ? a[0] : null;
        }
        if (value instanceof Object[]) {
            Object[] a = (Object[]) value;
            return a.length > 0 ? a[0] : null;
        }
        return value;
    }

    private static Object findProperty(GenericDocument doc, String key, int depth) {
        if (doc == null || depth > 3) return null;
        try {
            Set<String> names = doc.getPropertyNames();
            if (names == null) return null;
            for (String name : names) {
                if (key.equalsIgnoreCase(name)) {
                    return doc.getProperty(name);
                }
            }
            for (String name : names) {
                Object value = doc.getProperty(name);
                if (value instanceof GenericDocument) {
                    Object nested = findProperty((GenericDocument) value, key, depth + 1);
                    if (nested != null) return nested;
                }
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }
}
