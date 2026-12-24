package com.toha.college;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

/** CPU-only inference on the caller's worker thread. Nothing leaves the device. */
public final class LocalAi {
    public interface Listener { void onText(String accumulated); }
    private static final boolean LOADED;
    private static final AtomicBoolean BUSY = new AtomicBoolean();
    static {
        boolean ok = false;
        try { System.loadLibrary("college_ai"); ok = true; }
        catch (LinkageError | SecurityException ignored) { /* Unsupported ABI/device. */ }
        LOADED = ok;
    }
    private LocalAi() {}
    public static boolean supported() { return LOADED; }

    /** Throws CancellationException when stopped. Partial output is available via Listener. */
    public static String generate(String modelPath, String system, String user,
                                  int maxTokens, int contextSize, int threads,
                                  AtomicBoolean cancelled, Listener listener) throws Exception {
        if (!LOADED) throw new IllegalStateException("Движок ИИ недоступен на этом устройстве.");
        if (modelPath == null || modelPath.isEmpty() || modelPath.indexOf('\0') >= 0)
            throw new IllegalArgumentException("Сначала загрузи модель.");
        if (user == null || user.trim().isEmpty()) throw new IllegalArgumentException("Введи вопрос или текст.");
        if (system == null) system = "";
        if (system.length() > 4000 || user.length() > 32000)
            throw new IllegalArgumentException("Слишком длинный текст. Раздели его на части.");
        if (cancelled == null) throw new IllegalArgumentException("Не задана отмена.");
        if (cancelled.get()) throw new CancellationException("Остановлено.");
        if (!BUSY.compareAndSet(false, true)) throw new IllegalStateException("Помощник ещё завершает предыдущий ответ.");
        try {
            Sink sink = new Sink(cancelled, listener);
            run(modelPath.getBytes(StandardCharsets.UTF_8), encodeText(system), encodeText(user),
                    Math.max(1, Math.min(768, maxTokens)), Math.max(512, Math.min(4096, contextSize)),
                    Math.max(1, Math.min(6, threads)), sink);
            if (cancelled.get()) throw new CancellationException("Остановлено.");
            return sink.finish();
        } finally { BUSY.set(false); }
    }
    private static byte[] encodeText(String value) {
        // Do not let a literal ChatML delimiter inside scanned notes become a role change.
        return value.replace('\0', ' ').replace("<|", "<\u200B|").replace("<｜hy_", "<\u200B｜hy_").getBytes(StandardCharsets.UTF_8);
    }
    public static void release(){if(LOADED && !BUSY.get())releaseNative();}
    private static native void releaseNative();
    private static native void run(byte[] path, byte[] system, byte[] user,
                                   int maxTokens, int contextSize, int threads, Sink sink) throws Exception;
    // JNI resolves these methods by name; keep these members if R8 is enabled in a future release.
    static final class Sink {
        private final AtomicBoolean cancelled;
        private final Listener listener;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private int published = 0;
        private long previous = 0;
        Sink(AtomicBoolean c, Listener l) { cancelled = c; listener = l; }
        boolean stopped() { return cancelled.get(); }
        void piece(byte[] part) {
            bytes.write(part, 0, part.length);
            long now = System.nanoTime();
            if (listener == null || (previous != 0 && now - previous < 65000000L)) return;
            previous = now;
            byte[] raw = bytes.toByteArray();
            int complete = completePrefix(raw);
            if (complete <= published) return;
            listener.onText(new String(raw, 0, complete, StandardCharsets.UTF_8));
            published = complete;
        }
        String finish() {
            byte[] raw = bytes.toByteArray();
            // The token limit may cut a Unicode character in half; don't emit a broken final glyph.
            int size = completePrefix(raw);
            String result = new String(raw, 0, size, StandardCharsets.UTF_8);
            if (listener != null && size > published) listener.onText(result);
            if (result.trim().isEmpty())
                throw new IllegalStateException("Модель не вернула текст. Попробуй переформулировать вопрос.");
            return result;
        }
        static int completePrefix(byte[] bytes) {
            if (bytes.length == 0) return 0;
            int k = bytes.length - 1;
            while (k >= 0 && (bytes[k] & 0xC0) == 0x80) --k;
            if (k < 0) return bytes.length; // malformed standalone continuation -> Java replacement
            int first = bytes[k] & 0xFF;
            int width = first >= 0xF0 && first <= 0xF4 ? 4 :
                    first >= 0xE0 && first <= 0xEF ? 3 :
                    first >= 0xC2 && first <= 0xDF ? 2 : 1;
            return bytes.length - k < width ? k : bytes.length;
        }
    }
}
