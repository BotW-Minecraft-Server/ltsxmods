package link.botwmcs.ltsxcore.client.gui.utils.animations;

import net.minecraft.util.Util;

/** Reversible, frame-rate independent slide. Share one instance across frames of a single widget. */
public final class SlideAnimate {
    private final int openMillis;
    private final int closeMillis;
    private long lastFrame;
    private float position;
    private boolean running;

    public SlideAnimate(int openMillis, int closeMillis) {
        if (openMillis <= 0 || closeMillis <= 0) throw new IllegalArgumentException("Expected positive durations");
        this.openMillis = openMillis;
        this.closeMillis = closeMillis;
    }

    public float update(boolean open) {
        return update(open, Util.getMillis());
    }

    /** Returns the visible fraction from 0 to 1. Supply a monotonic clock in milliseconds. */
    public float update(boolean open, long now) {
        if (!running) {
            if (!open) return 0;
            lastFrame = now;
            running = true;
        }
        float elapsed = Math.max(0, now - lastFrame);
        lastFrame = now;
        position = Math.clamp(position + (open ? elapsed / openMillis : -elapsed / closeMillis), 0F, 1F);
        if (!open && position == 0) running = false;
        // Ease out on entry and retrace the same curve on reversal.
        return position * (2 - position);
    }

    public void clear() {
        running = false;
        position = 0;
    }
}
