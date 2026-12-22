package br.eriktails.abccar.watch;

import br.eriktails.abccar.watch.core.Command;

/**
 * Watch-side configuration. The watch no longer talks to the car module; it
 * only relays memory/full-down clicks to the phone app that holds the BLE link.
 */
public final class WatchConfig {

    private WatchConfig() {
    }

    public static boolean isSupportedCommand(Command command) {
        return command != null && (command.isMemoryCommand() || command == Command.FULL_DOWN);
    }

    public static String label(Command command) {
        if (command == null) return "Comando";
        switch (command) {
            case MEMORY_ONE:
                return "Memória 1";
            case MEMORY_TWO:
                return "Memória 2";
            case MEMORY_THREE:
                return "Memória 3";
            case FULL_DOWN:
                return "Descer tudo";
            default:
                return command.name();
        }
    }
}
