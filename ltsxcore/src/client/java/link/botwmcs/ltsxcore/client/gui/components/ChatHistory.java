package link.botwmcs.ltsxcore.client.gui.components;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import link.botwmcs.ltsxcore.api.chat.ChatMessageId;
import link.botwmcs.ltsxcore.client.api.chat.ChatLayoutContext;
import link.botwmcs.ltsxcore.client.api.chat.ChatLine;
import link.botwmcs.ltsxcore.client.api.chat.ChatLineHandle;
import link.botwmcs.ltsxcore.client.api.chat.ChatLineId;
import link.botwmcs.ltsxcore.client.api.chat.ChatLineLayout;
import link.botwmcs.ltsxcore.client.api.chat.ComponentChatLine;
import link.botwmcs.ltsxcore.client.chat.ClientChatSession;
import link.botwmcs.ltsxcore.client.mixin.ChatComponentAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.MessageSignature;
import org.jspecify.annotations.Nullable;

/** One history, oldest first. Layout distances are measured upwards from the newest bottom edge. */
final class ChatHistory {
    private static final int LIMIT = 100;
    private final Minecraft client;
    private final LinkedHashMap<ChatLineId, Entry> entries = new LinkedHashMap<>();
    private long sequence;
    private Predicate<GuiMessage> filter = message -> true;
    private Metrics metrics;
    private List<Placed> placed = List.of();
    private boolean dirty;
    private int totalHeight;
    private int offset;
    private boolean unread;

    ChatHistory(Minecraft client) {
        this.client = client;
    }

    record Metrics(Font font, Language language, int width, int lineHeight, int baseline, boolean colors) {}
    record Placed(ChatLineHandle handle, ChatLineLayout layout, int time, GuiMessageTag tag, int bottom,
                  boolean text) {
        int top() { return bottom + layout.height(); }
    }
    record Saved(GuiMessage original, ChatLine line, boolean edited, boolean deleting, String moduleId) {}

    private static final class Entry {
        final Handle handle;
        GuiMessage original;
        ChatLine line;
        boolean edited;
        boolean deleting;
        boolean retired;
        ChatLineLayout layout;

        Entry(Handle handle, Saved saved) {
            this.handle = handle;
            original = saved.original;
            line = saved.line;
            edited = saved.edited;
            deleting = saved.deleting;
        }

        GuiMessageTag tag() {
            return edited && original.signature() != null
                    ? GuiMessageTag.chatModified(original.content().getString()) : original.tag();
        }
    }

    void checkThread() {
        if (!client.isSameThread()) throw new IllegalStateException("Chat requires the client thread");
    }

    private final class Handle implements ChatLineHandle {
        private final ChatLineId id = new ChatLineId(++sequence);
        private final String moduleId;
        private final @Nullable ChatMessageId remoteId;
        private long revision;

        Handle(String moduleId, @Nullable ChatMessageId remoteId) {
            this.moduleId = moduleId;
            this.remoteId = remoteId;
            this.revision = remoteId == null ? 0 : 1;
        }

        @Override public String moduleId() { return moduleId; }
        @Override public Optional<ChatMessageId> messageId() { return Optional.ofNullable(remoteId); }
        @Override public long revision() { return revision; }

        void removed() {
            if (remoteId != null) ClientChatSession.removed(this);
        }

        @Override public ChatLineId id() { return id; }

        @Override public Optional<ChatLine> current() {
            checkThread();
            Entry entry = entries.get(id);
            return entry == null || entry.retired ? Optional.empty() : Optional.of(entry.line);
        }

        @Override public boolean replace(ChatLine line) {
            checkThread();
            Entry entry = entries.get(id);
            if (entry == null || entry.retired) return false;
            entry.line = Objects.requireNonNull(line);
            entry.edited = true;
            invalidateLayout();
            return true;
        }

        @Override public boolean remove() {
            if (current().isEmpty()) return false;
            entries.remove(id);
            dirty = true;
            removed();
            return true;
        }

        @Override public void invalidateLayout() {
            checkThread();
            Entry entry = entries.get(id);
            if (entry != null && !entry.retired) {
                entry.layout = null;
                dirty = true;
            }
        }
    }

    void filter(Predicate<GuiMessage> filter) {
        this.filter = Objects.requireNonNull(filter);
        dirty = true;
    }

    ChatLineHandle add(GuiMessage message, ChatLine line, String owner, @Nullable ChatMessageId remoteId) {
        checkThread();
        var handle = new Handle(owner, remoteId);
        if (!filter.test(message)) return handle;
        entries.put(handle.id, new Entry(handle, new Saved(message, Objects.requireNonNull(line), false, false, owner)));
        if (entries.size() > LIMIT) entries.pollFirstEntry().getValue().handle.removed();
        if (offset > 0) unread = true;
        dirty = true;
        return handle;
    }

    boolean replaceRemote(ChatLineHandle target, long revision, ChatLine line) {
        checkThread();
        Entry entry = entries.get(target.id());
        if (entry == null || entry.handle != target || entry.handle.remoteId == null
                || revision <= entry.handle.revision) return false;
        var message = new GuiMessage(entry.original.addedTime(), line.content(), null, entry.original.source(), null);
        if (!filter.test(message) || !target.replace(line)) return false;
        entry.original = message;
        entry.handle.revision = revision;
        return true;
    }

    void delete(MessageSignature signature, int now) {
        for (var entry : entries.sequencedValues().reversed()) {
            if (signature.equals(entry.original.signature())) {
                entry.deleting = true;
                expire(entry, now);
                return;
            }
        }
    }

    private void expire(Entry entry, int now) {
        if (now - entry.original.addedTime() < 60) return;
        // Keep the anchor, discard the original body and revoke every operation on its handle.
        entry.original = ChatComponentAccess.deletedMarker(entry.original);
        entry.line = ComponentChatLine.of(entry.original.content());
        entry.layout = null;
        entry.deleting = false;
        entry.retired = true;
        dirty = true;
    }

    void tick(int now) {
        // Callbacks may remove or replace themselves or other entries.
        for (Entry entry : List.copyOf(entries.values())) {
            if (entry.retired || !entries.containsKey(entry.handle.id())) continue;
            if (entry.deleting) expire(entry, now);
            if (entry.retired) continue;
            try {
                entry.line.tick(entry.handle);
            } catch (RuntimeException failure) {
                ClientChatSession.rejected(entry.handle, failure);
            }
        }
    }

    List<Saved> save() {
        // A local state restore cannot recreate a server-side delivery or an expired action.
        return entries.values().stream().filter(e -> e.handle.remoteId == null)
                .map(e -> new Saved(e.original, e.line, e.edited, e.deleting, e.handle.moduleId)).toList();
    }

    void restore(List<Saved> saved) {
        clear();
        for (var snapshot : saved) {
            var handle = new Handle(snapshot.moduleId(), null);
            entries.put(handle.id, new Entry(handle, snapshot));
        }
    }

    void clear() {
        for (var entry : entries.values()) entry.handle.removed();
        entries.clear();
        placed = List.of();
        totalHeight = 0;
        reset();
        dirty = true;
    }

    void invalidate() {
        metrics = null;
        dirty = true;
    }

    boolean dirty() { return dirty; }
    int offset() { return offset; }
    int totalHeight() { return totalHeight; }
    boolean unread() { return unread; }

    void reset() {
        offset = 0;
        unread = false;
    }

    void scroll(int pixels, int viewport) {
        offset = Math.clamp((long) offset + pixels, 0, Math.max(0, totalHeight - viewport));
        if (offset == 0) unread = false;
    }

    List<Placed> layout(Metrics next, int viewport) {
        boolean remeasure = !next.equals(metrics);
        if (dirty || remeasure) {
            var rows = new ArrayList<Placed>();
            int height = 0;
            var iterator = entries.sequencedValues().reversed().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                if (remeasure) entry.layout = null;
                if (!filter.test(entry.original)) continue;
                var tag = entry.tag();
                if (entry.layout == null) {
                    var context = new ChatLayoutContext(next.font, next.width, next.lineHeight, next.baseline, tag, next.colors);
                    try {
                        entry.layout = entry.line.layout(context);
                        int pixels = entry.layout.height();
                        if (pixels <= 0 || pixels > Integer.MAX_VALUE / (LIMIT + 1)) {
                            throw new IllegalArgumentException("Invalid chat line height");
                        }
                    } catch (RuntimeException failure) {
                        if (entry.handle.remoteId == null) throw failure;
                        iterator.remove();
                        ClientChatSession.rejected(entry.handle, failure);
                        continue;
                    }
                }
                rows.add(new Placed(entry.handle, entry.layout, entry.original.addedTime(), tag, height,
                        entry.line instanceof ComponentChatLine));
                height = Math.addExact(height, entry.layout.height());
            }
            if (offset > 0) restoreAnchor(rows);
            placed = List.copyOf(rows);
            totalHeight = height;
            metrics = next;
            dirty = false;
        }
        scroll(0, viewport);
        return placed;
    }

    private void restoreAnchor(List<Placed> rows) {
        // Anchor the lowest visible entry. If it disappeared, keep its nearest older neighbour still.
        for (Placed previous : placed) {
            if (previous.top() <= offset) continue;
            for (Placed row : rows) {
                if (row.handle == previous.handle) {
                    offset = row.bottom + Math.min(offset - previous.bottom, row.layout.height() - 1);
                    return;
                }
            }
        }
    }
}
