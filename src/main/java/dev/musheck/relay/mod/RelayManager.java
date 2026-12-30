package dev.musheck.relay.mod;

import dev.musheck.relay.core.Codec;
import dev.musheck.relay.core.RelayClient;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

/**
 * Everything between the game and the relay: detects 2b2t, keeps the relay connection, routes
 * whispers, and shows relay messages in the 2b2t whisper format.
 */
public final class RelayManager {
    private static final Pattern WHISPER_CMD = Pattern.compile("^(?:w|msg|tell|whisper)\\s+([A-Za-z0-9_]{1,16})\\s+(.+)$", Pattern.DOTALL);
    private static final Pattern REPLY_CMD = Pattern.compile("^(r|reply|l|last)\\s+(.+)$", Pattern.DOTALL);
    private static final Pattern ADDRESS_2B2T = Pattern.compile("^(.+\\.)?2b2t\\.org\\.?(:\\d+)?$");
    private static final long FALLBACK_WINDOW_MS = 2500;

    private final Minecraft mc = Minecraft.getInstance();
    private final RelayConfig config;
    private final Path stateRoot;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "relay2b2t");
        t.setDaemon(true);
        return t;
    });

    private volatile RelayClient client;
    private volatile boolean on2b2t;
    private volatile String detectedBy = "";
    private volatile boolean connecting;
    private volatile int generation;
    private volatile long reconnectDelay = 5;
    private volatile String lastError = "";

    /** Who last messaged us / whom we last messaged (for /r and /l). */
    private volatile String lastIncoming;
    private volatile String lastOutgoing;
    /** Commands we send ourselves, which must not be intercepted again. */
    private volatile String bypass;
    /** prefer = INGAME: the whisper just sent in-game, to re-send if 2b2t refuses it. */
    private volatile Pending pending;

    private record Pending(String name, UUID uuid, String text, long at) {}

    RelayManager(RelayConfig config, Path stateRoot) {
        this.config = config;
        this.stateRoot = stateRoot;
    }

    RelayConfig config() {
        return config;
    }

    // ---- 2b2t detection and connection --------------------------------------------------------

    void onJoin() {
        ServerData server = mc.getCurrentServer();
        if (server == null) return; // singleplayer: relay is skipped
        String address = server.ip.toLowerCase(Locale.ROOT).trim();
        if (ADDRESS_2B2T.matcher(address).matches()) {
            mark2b2t("server address " + address);
        } else if (config.extraServers.stream().anyMatch(a -> a.equalsIgnoreCase(address))) {
            mark2b2t("configured server " + address);
        }
    }

    /** Proxies (e.g. ZenithProxy) pass 2b2t's tab list header through, which names the server. */
    public void onTabHeader(Component header) {
        if (on2b2t || header == null || mc.getCurrentServer() == null) return;
        if (header.getString().toLowerCase(Locale.ROOT).contains("2b2t")) mark2b2t("tab list header");
    }

    private void mark2b2t(String reason) {
        if (on2b2t) return;
        on2b2t = true;
        detectedBy = reason;
        RelayMod.LOG.info("2b2t detected ({}); connecting to the relay", reason);
        connect();
    }

    void onDisconnect() {
        on2b2t = false;
        detectedBy = "";
        generation++;
        RelayClient c = client;
        client = null;
        if (c != null) c.close();
        pending = null;
    }

    boolean on2b2t() {
        return on2b2t;
    }

    void refresh() {
        RelayClient c = client;
        client = null;
        generation++;
        if (c != null) c.close();
        reconnectDelay = 5;
        if (on2b2t) {
            connect();
        } else {
            say("not on 2b2t; the relay connects when you join it");
        }
    }

    private synchronized void connect() {
        if (connecting || !on2b2t) return;
        connecting = true;
        int gen = generation;
        RelayClient.Config cfg = new RelayClient.Config();
        cfg.relayUrl = config.relayUrl;
        GameSession session = new GameSession(mc);
        cfg.stateDir = stateRoot.resolve(session.uuid().toString());
        RelayClient.connect(cfg, session, new Listener(gen)).whenComplete((c, err) -> {
            connecting = false;
            if (err != null) {
                Throwable cause = err instanceof CompletionException && err.getCause() != null ? err.getCause() : err;
                lastError = cause.getMessage();
                RelayMod.LOG.warn("relay connection failed: {}", lastError);
                if (cause instanceof RelayClient.RelayException re && "auth_failed".equals(re.code)) {
                    say("relay login failed: " + re.getMessage());
                } else {
                    scheduleReconnect(gen);
                }
                return;
            }
            if (gen != generation || !on2b2t) {
                c.close();
                return;
            }
            client = c;
            lastError = "";
            reconnectDelay = 5;
            RelayMod.LOG.info("connected to {} ({})", config.relayUrl, c.verified() ? "verified device" : "unverified device");
        });
    }

    private void scheduleReconnect(int gen) {
        long delay = reconnectDelay;
        reconnectDelay = Math.min(reconnectDelay * 2, 120);
        scheduler.schedule(() -> {
            if (gen == generation && on2b2t && client == null) connect();
        }, delay, TimeUnit.SECONDS);
    }

    private final class Listener implements RelayClient.Listener {
        private final int gen;

        Listener(int gen) {
            this.gen = gen;
        }

        @Override
        public void onMessage(RelayClient.Incoming m) {
            if (isIgnored(m.from())) return;
            // Names come from our pins or Mojang (may need a network call): resolve off-thread.
            RelayClient c = client;
            String toFallback = m.fromSelf() && c != null ? c.displayName(m.to()) : null;
            mc.execute(() -> {
                if (m.fromSelf()) {
                    String to = nameFor(m.to(), toFallback);
                    show(WhisperStyle.outgoing(outgoingStyle(), config.icon, to, m.text()));
                } else {
                    String name = nameFor(m.from(), m.fromName());
                    lastIncoming = name;
                    show(WhisperStyle.incoming(incomingStyle(), config.icon, name, m.text(), m.warning()));
                }
            });
        }

        @Override
        public void onNotice(String text) {
            RelayMod.LOG.info("relay: {}", text);
        }

        @Override
        public void onWarning(String text) {
            RelayMod.LOG.warn("relay: {}", text);
            say(text);
        }

        @Override
        public void onBlocked(UUID from, String text) {
            RelayMod.LOG.warn("relay: {}", text);
            if (!isIgnored(from)) say(text);
        }

        @Override
        public void onDisconnected(String reason) {
            if (gen != generation) return;
            client = null;
            lastError = reason;
            RelayMod.LOG.info("relay disconnected: {}", reason);
            if (on2b2t) scheduleReconnect(gen);
        }
    }

    // ---- outgoing whispers ----------------------------------------------------------------------

    /** Fabric's ALLOW_COMMAND: returns false when the relay takes over the command. */
    boolean onCommand(String command) {
        if (command.equals(bypass)) {
            bypass = null;
            return true;
        }
        if (!on2b2t) return true;
        String target;
        String text;
        boolean reply;
        Matcher w = WHISPER_CMD.matcher(command);
        Matcher r = REPLY_CMD.matcher(command);
        if (w.matches()) {
            target = w.group(1);
            text = w.group(2);
            reply = false;
        } else if (r.matches()) {
            String verb = r.group(1).toLowerCase(Locale.ROOT);
            target = verb.startsWith("r") ? lastIncoming : lastOutgoing;
            text = r.group(2);
            reply = true;
        } else {
            return true;
        }
        if (target == null) return true; // nobody to reply to yet: let 2b2t answer as usual
        ClientPacketListener conn = mc.getConnection();
        PlayerInfo info = Compat.playerInfo(conn, target);
        if (info == null) return true; // not online on 2b2t: let 2b2t say so
        String name = Compat.name(info);
        UUID uuid = Compat.id(info);
        RelayClient c = client;
        if (c == null) return true;

        if (config.prefer == RelayConfig.Prefer.INGAME) {
            pending = new Pending(name, uuid, text, System.currentTimeMillis());
            lastOutgoing = name;
            if (reply) {
                // Our /r or /l target may differ from 2b2t's (relay conversations); be explicit.
                sendInGame("w " + name + " " + text);
                return false;
            }
            return true;
        }

        sendViaRelay(c, name, uuid, text).thenAccept(sent -> {
            if (!sent) mc.execute(() -> sendInGame(reply ? "w " + name + " " + text : command));
        });
        return false;
    }

    /** Sends through the relay if the player is reachable there; completes with false otherwise. */
    private CompletableFuture<Boolean> sendViaRelay(RelayClient c, String name, UUID tabUuid, String text) {
        // The tab list says who is online; Mojang (or our pins) confirms which account a name is,
        // so a proxy or fake server cannot point a name at someone else's keys.
        return c.resolveName(name)
                .thenCompose(uuid -> {
                    if (!uuid.equals(tabUuid)) {
                        say("tab list and Mojang disagree about " + name + "; not using the relay");
                        return CompletableFuture.completedFuture(false);
                    }
                    return c.isOnline(uuid).thenCompose(online -> online
                            ? c.sendText(uuid, text).thenApply(res -> {
                                mc.execute(() -> {
                                    lastOutgoing = name;
                                    for (String n : res.notes()) say(n);
                                    show(WhisperStyle.outgoing(outgoingStyle(), config.icon, name, text));
                                });
                                return true;
                            })
                            : CompletableFuture.completedFuture(false));
                })
                .exceptionally(t -> {
                    Throwable cause = t instanceof CompletionException && t.getCause() != null ? t.getCause() : t;
                    RelayMod.LOG.warn("relay send to {} failed: {}", name, cause.toString());
                    if (cause instanceof RelayClient.RelayException re) say(re.getMessage() + "; sending in-game");
                    return false;
                });
    }

    private void sendInGame(String command) {
        ClientPacketListener conn = mc.getConnection();
        if (conn == null) return;
        bypass = command;
        conn.sendCommand(command);
    }

    // ---- incoming game messages -----------------------------------------------------------------

    /** Fabric's ALLOW_GAME: tracks whispers, learns their style, hides ignored players. */
    boolean onGameMessage(Component message, boolean overlay) {
        if (overlay || !on2b2t) return true;
        String plain = message.getString();
        Matcher in = WhisperStyle.INCOMING.matcher(plain);
        if (in.matches()) {
            String name = in.group(1);
            if (config.ignored.containsKey(name.toLowerCase(Locale.ROOT))) return false;
            lastIncoming = name;
            remember(message, true);
            return true;
        }
        Matcher out = WhisperStyle.OUTGOING.matcher(plain);
        if (out.matches()) {
            lastOutgoing = out.group(1);
            remember(message, false);
            Pending p = pending;
            if (p != null && p.name().equalsIgnoreCase(out.group(1))) pending = null; // delivered
            return true;
        }
        Pending p = pending;
        if (p != null && System.currentTimeMillis() - p.at() < FALLBACK_WINDOW_MS && looksUndelivered(plain)) {
            pending = null;
            RelayClient c = client;
            if (c != null) {
                sendViaRelay(c, p.name(), p.uuid(), p.text()).thenAccept(sent -> {
                    if (sent) say("2b2t did not deliver that, so it went through the relay");
                });
            }
        }
        return true;
    }

    private boolean looksUndelivered(String plain) {
        String s = plain.trim();
        for (String re : config.undeliveredPatterns) {
            try {
                if (Pattern.compile(re, Pattern.CASE_INSENSITIVE).matcher(s).matches()) return true;
            } catch (RuntimeException e) {
                // bad user pattern: ignore
            }
        }
        return false;
    }

    private void remember(Component message, boolean incoming) {
        WhisperStyle.Saved s = WhisperStyle.capture(message, incoming ? WhisperStyle.INCOMING : WhisperStyle.OUTGOING);
        if (s == null) return;
        if (incoming) config.incomingStyle = s;
        else config.outgoingStyle = s;
        config.save();
    }

    private WhisperStyle.Saved incomingStyle() {
        return config.incomingStyle != null ? config.incomingStyle : new WhisperStyle.Saved();
    }

    private WhisperStyle.Saved outgoingStyle() {
        return config.outgoingStyle != null ? config.outgoingStyle : new WhisperStyle.Saved();
    }

    // ---- helpers for commands -------------------------------------------------------------------

    RelayClient client() {
        return client;
    }

    String status() {
        RelayClient c = client;
        StringBuilder sb = new StringBuilder();
        sb.append("server: ").append(config.relayUrl).append('\n');
        sb.append("prefer: ").append(config.prefer.name().toLowerCase(Locale.ROOT)).append('\n');
        sb.append("on 2b2t: ").append(on2b2t ? "yes (" + detectedBy + ")" : "no").append('\n');
        if (c != null) {
            sb.append("relay: connected, device ").append(c.deviceId()).append(c.verified() ? " (Mojang-verified)" : " (unverified)");
        } else {
            sb.append("relay: not connected").append(lastError.isEmpty() ? "" : " (" + lastError + ")");
        }
        return sb.toString();
    }

    /** Resolves a name to a uuid: the tab list if the player is online, else Mojang. */
    CompletableFuture<UUID> uuidOf(String name) {
        ClientPacketListener conn = mc.getConnection();
        PlayerInfo info = Compat.playerInfo(conn, name);
        if (info != null) return CompletableFuture.completedFuture(Compat.id(info));
        RelayClient c = client;
        if (c != null) return c.resolveName(name);
        return CompletableFuture.failedFuture(new IllegalStateException(name + " is not online and the relay is not connected"));
    }

    boolean isIgnored(UUID uuid) {
        return config.ignored.containsValue(uuid.toString());
    }

    private String nameFor(UUID uuid, String fallback) {
        ClientPacketListener conn = mc.getConnection();
        PlayerInfo info = conn == null ? null : conn.getPlayerInfo(uuid);
        if (info != null) return Compat.name(info);
        return fallback != null && Codec.isValidUsername(fallback) ? fallback : uuid.toString();
    }

    void show(Component c) {
        //? if >=26.2 {
        mc.gui.hud.getChat().addClientSystemMessage(c);
        //?} else if >=26.1 {
        /*mc.gui.getChat().addClientSystemMessage(c);
        *///?} else
        /*mc.gui.getChat().addMessage(c);*/
    }

    void say(String text) {
        mc.execute(() -> show(WhisperStyle.notice(text)));
    }
}
