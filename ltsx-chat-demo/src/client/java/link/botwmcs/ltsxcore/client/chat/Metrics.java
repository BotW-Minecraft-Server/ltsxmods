package link.botwmcs.ltsxcore.client.chat;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import net.minecraft.client.Minecraft;

final class Metrics {
    enum Kind { FPS, HEAP, TICK }
    record Sample(int fps, long heapMiB, double mspt) {
        double value(Kind kind) {
            return switch (kind) {
                case FPS -> fps;
                case HEAP -> heapMiB;
                case TICK -> mspt;
            };
        }
    }
    static final int CAPACITY = 32;
    final Deque<Sample> samples = new ArrayDeque<>();
    private long nextNanos;
    private volatile Sample last = new Sample(0, 0, 0);

    void sample(Minecraft mc) {
        long now = System.nanoTime();
        if (now < nextNanos) return;
        nextNanos = now + 500_000_000L;
        Runtime rt = Runtime.getRuntime();
        var server = mc.getSingleplayerServer();
        last = new Sample(mc.getFps(), (rt.totalMemory() - rt.freeMemory()) >> 20,
                server == null ? 0 : server.getCurrentSmoothedTickTime());
        if (samples.size() == CAPACITY) samples.removeFirst();
        samples.addLast(last);
    }

    String summary() {
        Sample s = last;
        return String.format(Locale.ROOT, "%d FPS     %d MiB     %.1f ms/tick", s.fps(), s.heapMiB(), s.mspt());
    }
}
