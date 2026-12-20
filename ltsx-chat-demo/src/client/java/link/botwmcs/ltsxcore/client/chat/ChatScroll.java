package link.botwmcs.ltsxcore.client.chat;

/**
 * The origin is the newest message's lower edge, in GUI pixels. Input may be fractional.
 * Keep an independent target and animation for each channel, even when a panel hides chat.
 */
final class ChatScroll {
    private static final long DURATION_MS = 205;
    private double from, target;
    private long started;
    private boolean unread;

    double target() { return target; }
    boolean unread() { return unread; }

    double position(long now) {
        double t = Math.clamp((now - started) / (double) DURATION_MS, 0.0, 1.0);
        double remaining = 1 - t;
        return target + (from - target) * remaining * remaining * remaining;
    }

    void move(double delta, int max, long now) {
        double next = Math.clamp(target + delta, 0, max);
        if (next == target) return;
        from = position(now);
        target = next;
        started = now;
        if (next == 0) unread = false;
    }

    void jump(double px, int max) {
        from = target = Math.clamp(px, 0, max);
        if (target == 0) unread = false;
    }

    void clamp(int max) {
        from = Math.clamp(from, 0, max);
        target = Math.clamp(target, 0, max);
        if (target == 0) unread = false;
    }

    void added(int pixels) {
        if (target <= 0) return;
        // Shift the entire animation by the new content height so the same message stays in view.
        from += pixels;
        target += pixels;
        unread = true;
    }
}
