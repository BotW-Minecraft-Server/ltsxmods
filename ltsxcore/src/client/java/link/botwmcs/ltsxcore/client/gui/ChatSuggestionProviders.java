package link.botwmcs.ltsxcore.client.gui;

import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import link.botwmcs.ltsxcore.api.chat.ChatCandidate;
import link.botwmcs.ltsxcore.api.chat.ChatSuggestionContext;
import link.botwmcs.ltsxcore.api.chat.ChatSuggestionProvider;
import link.botwmcs.ltsxcore.client.api.chat.ChatSuggestionIcon;
import net.minecraft.SharedConstants;
import net.minecraft.util.StringDecomposer;
import net.minecraft.util.StringUtil;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/** Combines independent provider results into the single range required by CommandSuggestions. */
public final class ChatSuggestionProviders {
    private record Source(ChatSuggestionProvider provider, @Nullable ChatSuggestionIcon icon) {}
    private record Entry(ChatCandidate candidate, @Nullable ChatSuggestionIcon icon) {}
    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();

    private ChatSuggestionProviders() {}

    public static void register(ChatSuggestionProvider provider, @Nullable ChatSuggestionIcon icon) {
        SOURCES.add(new Source(Objects.requireNonNull(provider), icon));
    }

    static @Nullable Suggestions collect(ChatSuggestionContext input) {
        var entries = new LinkedHashMap<String, Entry>();
        int closestStart = -1;
        for (Source source : SOURCES) {
            List<ChatCandidate> candidates;
            try {
                // Finish the query before merging so a failing provider cannot displace other results.
                candidates = List.copyOf(source.provider.suggest(input));
            } catch (RuntimeException failure) {
                LoggerFactory.getLogger("ltsxcore/chat").warn("Chat suggestion provider {} failed with {}",
                        source.provider.getClass().getName(), failure.getClass().getName());
                continue;
            }
            for (ChatCandidate candidate : candidates) {
                if (candidate.start() < closestStart || !valid(input, candidate)) continue;
                if (candidate.start() > closestStart) {
                    entries.clear();
                    closestStart = candidate.start();
                }
                entries.putIfAbsent(candidate.replacement(), new Entry(candidate, source.icon));
            }
        }
        if (entries.isEmpty()) return null;
        var range = StringRange.between(closestStart, input.cursor());
        boolean icons = entries.values().stream().anyMatch(entry -> entry.icon != null);
        List<Suggestion> choices = entries.values().stream()
                .<Suggestion>map(entry -> new ChatSuggestion(range, entry.candidate, entry.icon, icons)).toList();
        return new Suggestions(range, choices);
    }

    private static boolean valid(ChatSuggestionContext input, ChatCandidate candidate) {
        String text = input.text();
        int cursor = input.cursor();
        int start = candidate.start();
        String replacement = candidate.replacement();
        if (start < 0 || start > cursor
                || (start < text.length() && Character.isLowSurrogate(text.charAt(start)))) return false;
        // EditBox would silently truncate the suffix. Never convert a message into a slash command.
        int remaining = SharedConstants.MAX_CHAT_LENGTH - text.length() + cursor - start;
        if (replacement.isEmpty() || replacement.length() > remaining
                || !StringUtil.filterText(replacement).equals(replacement)
                || !StringDecomposer.filterBrokenSurrogates(replacement).equals(replacement)
                || text.substring(start, cursor).equals(replacement)) return false;
        String result = text.substring(0, start) + replacement + text.substring(cursor);
        return !result.stripLeading().startsWith("/");
    }
}
