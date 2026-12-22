package br.eriktails.abccar.voice;

import java.text.Normalizer;
import java.util.Locale;

import br.eriktails.abccar.core.Command;

/** Shared mapping between voice/assistant text and the supported command whitelist. */
public final class VoiceCommand {

    private VoiceCommand() {
    }

    public static boolean isSupported(Command command) {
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

    public static String normalize(String raw) {
        if (raw == null) return "";
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(decomposed.length());
        for (int i = 0; i < decomposed.length(); i++) {
            char c = decomposed.charAt(i);
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString().replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Maps an App Actions feature ID, deep-link value or natural phrase to a supported command. */
    public static Command parseFeature(String raw) {
        if (raw == null) return null;
        String original = raw.trim();
        if (original.isEmpty()) return null;
        if ("MEMORY_ONE".equalsIgnoreCase(original)) return Command.MEMORY_ONE;
        if ("MEMORY_TWO".equalsIgnoreCase(original)) return Command.MEMORY_TWO;
        if ("MEMORY_THREE".equalsIgnoreCase(original)) return Command.MEMORY_THREE;
        if ("FULL_DOWN".equalsIgnoreCase(original) || "FULLDOWN".equalsIgnoreCase(original)) {
            return Command.FULL_DOWN;
        }
        String n = normalize(original);
        if (n.contains("descer tudo") || n.contains("tudo baixo") || n.contains("baixar tudo")
                || n.contains("descer todos") || n.contains("full down")) {
            return Command.FULL_DOWN;
        }
        if (n.contains("memoria") || n.contains("memory")) {
            if (n.matches(".*\\b(1|um|one)\\b.*")) return Command.MEMORY_ONE;
            if (n.matches(".*\\b(2|dois|two)\\b.*")) return Command.MEMORY_TWO;
            if (n.matches(".*\\b(3|tres|three)\\b.*")) return Command.MEMORY_THREE;
        }
        return null;
    }

    public static Command memoryCommand(int numero) {
        switch (numero) {
            case 1:
                return Command.MEMORY_ONE;
            case 2:
                return Command.MEMORY_TWO;
            case 3:
                return Command.MEMORY_THREE;
            default:
                return null;
        }
    }
}
