package br.eriktails.abccar.watch.core;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Diagnóstico local: escreve no logcat (tag AbcCarPlus) e em um arquivo privado
 * files/diagnostics.log (limite ~128 KB). Nunca grava payloads completos nem chaves.
 */
public final class Diag {
    private static final String TAG = "AbcCarPlus";
    private static final String FILE_NAME = "diagnostics.log";
    private static final long MAX_BYTES = 128 * 1024;
    private static final Object LOCK = new Object();

    private Diag() {}

    public static void i(Context context, String scope, String message) {
        write(context, 'I', scope, message, null);
    }

    public static void w(Context context, String scope, String message) {
        write(context, 'W', scope, message, null);
    }

    public static void e(Context context, String scope, String message, Throwable error) {
        write(context, 'E', scope, message, error);
    }

    private static void write(Context context, char level, String scope, String message, Throwable error) {
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
        String text = message != null ? message : "";
        String line = time + " " + level + "/" + scope + ": " + text;
        try {
            if (level == 'E') Log.e(TAG, "[" + scope + "] " + text, error);
            else if (level == 'W') Log.w(TAG, "[" + scope + "] " + text);
            else Log.i(TAG, "[" + scope + "] " + text);
        } catch (Throwable ignored) {
        }
        Context app = context != null ? context.getApplicationContext() : null;
        if (app == null) return;
        synchronized (LOCK) {
            FileOutputStream out = null;
            try {
                File file = new File(app.getFilesDir(), FILE_NAME);
                if (file.length() > MAX_BYTES) {
                    // Mantém a metade mais recente do arquivo em vez de apagar tudo.
                    long keep = MAX_BYTES / 2;
                    long length = file.length();
                    byte[] tail = new byte[(int) Math.min(keep, length)];
                    java.io.RandomAccessFile raf = new java.io.RandomAccessFile(file, "r");
                    try {
                        raf.seek(length - tail.length);
                        raf.readFully(tail);
                    } finally {
                        raf.close();
                    }
                    FileOutputStream trim = new FileOutputStream(file, false);
                    try {
                        trim.write("...[histórico antigo truncado]...\n".getBytes(StandardCharsets.UTF_8));
                        trim.write(tail);
                    } finally {
                        trim.close();
                    }
                }
                StringBuilder sb = new StringBuilder(line).append('\n');
                if (error != null) {
                    sb.append("    ").append(error.getClass().getSimpleName());
                    if (error.getMessage() != null) sb.append(": ").append(error.getMessage());
                    sb.append('\n');
                    StackTraceElement[] st = error.getStackTrace();
                    if (st != null) {
                        int max = Math.min(st.length, 8);
                        for (int n = 0; n < max; n++) sb.append("    at ").append(st[n]).append('\n');
                    }
                }
                out = new FileOutputStream(file, true);
                out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (Throwable ignored) {
            } finally {
                if (out != null) {
                    try { out.close(); } catch (IOException ignored) {}
                }
            }
        }
    }

    public static String read(Context context) {
        Context app = context != null ? context.getApplicationContext() : null;
        if (app == null) return "(sem contexto)";
        File file = new File(app.getFilesDir(), FILE_NAME);
        if (!file.exists()) return "(sem registros de diagnóstico)";
        synchronized (LOCK) {
            try {
                byte[] data = new byte[(int) Math.min(file.length(), MAX_BYTES)];
                java.io.FileInputStream in = new java.io.FileInputStream(file);
                try {
                    int offset = 0;
                    while (offset < data.length) {
                        int r = in.read(data, offset, data.length - offset);
                        if (r < 0) break;
                        offset += r;
                    }
                } finally {
                    in.close();
                }
                return new String(data, StandardCharsets.UTF_8);
            } catch (Throwable t) {
                return "(falha ao ler diagnóstico: " + t.getClass().getSimpleName() + ")";
            }
        }
    }

    public static void clear(Context context) {
        Context app = context != null ? context.getApplicationContext() : null;
        if (app == null) return;
        synchronized (LOCK) {
            File file = new File(app.getFilesDir(), FILE_NAME);
            if (file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }
}
