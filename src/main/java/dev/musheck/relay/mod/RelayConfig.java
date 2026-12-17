package dev.musheck.relay.mod;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** {@code config/2b2t-relay.json}. Changed through {@code /relay} commands or by hand. */
public final class RelayConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public enum Prefer { RELAY, INGAME }

    /** Relay WebSocket URL. Run your own relay and point this at it. */
    public String relayUrl = "wss://relay.musheck.dev/ws";
    /** Route whispers through the relay first, or only when 2b2t refuses to deliver them. */
    public Prefer prefer = Prefer.RELAY;
    /** Extra server addresses that lead to 2b2t (e.g. your ZenithProxy). */
    public List<String> extraServers = new ArrayList<>();
    /** Players whose whispers are hidden: lower-case name → uuid. */
    public Map<String, String> ignored = new TreeMap<>();
    /** Shown in front of relay messages. */
    public String icon = "✉";
    /**
     * 2b2t replies that mean an in-game whisper was not delivered (case-insensitive regex). With
     * prefer = INGAME, such a reply right after a whisper re-sends it through the relay.
     */
    public List<String> undeliveredPatterns = new ArrayList<>(List.of(
            "^player (is )?not online\\.?$",
            "^that player is not online\\.?$",
            "^(you )?(cannot|can't|can not) (message|whisper) (this|that) player.*",
            "^.* is not online\\.?$"));
    /** Whisper styling copied from the last real 2b2t whisper (so relay messages look identical). */
    public WhisperStyle.Saved incomingStyle;
    public WhisperStyle.Saved outgoingStyle;

    private transient Path file;

    public static RelayConfig load(Path file) {
        RelayConfig c = null;
        try {
            if (Files.exists(file)) c = GSON.fromJson(Files.readString(file), RelayConfig.class);
        } catch (Exception e) {
            RelayMod.LOG.warn("could not read {}, using defaults: {}", file, e.toString());
        }
        if (c == null) c = new RelayConfig();
        if (c.prefer == null) c.prefer = Prefer.RELAY;
        if (c.extraServers == null) c.extraServers = new ArrayList<>();
        if (c.ignored == null) c.ignored = new TreeMap<>();
        if (c.undeliveredPatterns == null) c.undeliveredPatterns = new ArrayList<>();
        if (c.icon == null || c.icon.isBlank()) c.icon = "✉";
        c.file = file;
        c.save();
        return c;
    }

    public synchronized void save() {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(this));
        } catch (IOException e) {
            RelayMod.LOG.warn("could not save {}: {}", file, e.toString());
        }
    }
}
