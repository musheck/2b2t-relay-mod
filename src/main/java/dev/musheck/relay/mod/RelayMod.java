package dev.musheck.relay.mod;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.musheck.relay.core.Pins;
import dev.musheck.relay.core.RelayClient;
import java.net.URI;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BiFunction;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

//? if >=26.1 {
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;
//?} else {
/*import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;
*///?}

public final class RelayMod implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("2b2t-relay");
    private static RelayManager manager;

    public static RelayManager manager() {
        return manager;
    }

    @Override
    public void onInitializeClient() {
        var configDir = FabricLoader.getInstance().getConfigDir();
        RelayConfig config = RelayConfig.load(configDir.resolve("2b2t-relay.json"));
        manager = new RelayManager(config, configDir.resolve("2b2t-relay"));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> manager.onJoin());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> manager.onDisconnect());
        ClientSendMessageEvents.ALLOW_COMMAND.register(manager::onCommand);
        ClientReceiveMessageEvents.ALLOW_GAME.register(manager::onGameMessage);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(relayCommand()));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> relayCommand() {
        return literal("relay")
                .executes(c -> say(c, manager.status()))
                .then(literal("status").executes(c -> say(c, manager.status())))
                .then(literal("prefer")
                        .then(literal("relay").executes(c -> setPrefer(c, RelayConfig.Prefer.RELAY)))
                        .then(literal("ingame").executes(c -> setPrefer(c, RelayConfig.Prefer.INGAME))))
                .then(literal("server").then(argument("url", StringArgumentType.greedyString()).executes(c -> {
                    String url = StringArgumentType.getString(c, "url").trim();
                    try {
                        RelayClient.host(url);
                        if (!URI.create(url).getScheme().equals("wss")) return err(c, "use a wss:// address");
                    } catch (RuntimeException e) {
                        return err(c, "invalid address: " + e.getMessage());
                    }
                    manager.config().relayUrl = url;
                    manager.config().save();
                    manager.refresh();
                    return say(c, "relay server set to " + url);
                })))
                .then(literal("addserver").then(argument("address", StringArgumentType.word()).executes(c -> {
                    String a = StringArgumentType.getString(c, "address").toLowerCase(Locale.ROOT);
                    if (!manager.config().extraServers.contains(a)) manager.config().extraServers.add(a);
                    manager.config().save();
                    return say(c, a + " now counts as 2b2t (reconnect to it to apply)");
                })))
                .then(literal("removeserver").then(argument("address", StringArgumentType.word()).executes(c -> {
                    String a = StringArgumentType.getString(c, "address").toLowerCase(Locale.ROOT);
                    manager.config().extraServers.remove(a);
                    manager.config().save();
                    return say(c, "removed " + a);
                })))
                .then(literal("refresh").executes(c -> {
                    manager.refresh();
                    return say(c, "reconnecting to the relay");
                }))
                .then(literal("ignore").then(argument("player", StringArgumentType.word()).executes(c -> {
                    String name = StringArgumentType.getString(c, "player");
                    manager.uuidOf(name).whenComplete((uuid, t) -> {
                        if (t != null) {
                            manager.say("could not find " + name + ": " + cause(t).getMessage());
                            return;
                        }
                        manager.config().ignored.put(name.toLowerCase(Locale.ROOT), uuid.toString());
                        manager.config().save();
                        manager.say("ignoring whispers from " + name + " (in-game and relay)");
                    });
                    return 1;
                })))
                .then(literal("unignore").then(argument("player", StringArgumentType.word()).executes(c -> {
                    String name = StringArgumentType.getString(c, "player").toLowerCase(Locale.ROOT);
                    boolean removed = manager.config().ignored.remove(name) != null;
                    manager.config().save();
                    return say(c, removed ? "no longer ignoring " + name : name + " was not ignored");
                })))
                .then(literal("ignorelist").executes(c -> say(c, manager.config().ignored.isEmpty()
                        ? "nobody is ignored" : "ignored: " + String.join(", ", manager.config().ignored.keySet()))))
                // Only needed for a device that is not Mojang-verified: the player names the exact
                // device, after comparing safety numbers with its owner.
                .then(literal("trust").then(argument("player", StringArgumentType.word())
                        .executes(c -> devices(c, StringArgumentType.getString(c, "player")))
                        .then(argument("device", StringArgumentType.word())
                                .executes(c -> withClient(c, (rc, uuid) -> rc.trust(uuid, StringArgumentType.getString(c, "device"))
                                        .thenApply(id -> "now using device " + id + " of " + StringArgumentType.getString(c, "player")
                                                + ". Messages from it are marked as not Mojang-verified."))))))
                .then(literal("untrust").then(argument("player", StringArgumentType.word())
                        .executes(c -> withClient(c, (rc, uuid) -> CompletableFuture.completedFuture(
                                "removed your trust for " + rc.untrust(uuid) + " device(s) of " + StringArgumentType.getString(c, "player"))))))
                .then(literal("verify").then(argument("player", StringArgumentType.word())
                        .executes(c -> withClient(c, (rc, uuid) -> rc.safetyNumber(uuid).thenApply(n ->
                                "safety number with " + StringArgumentType.getString(c, "player") + ": " + n
                                        + "\nCompare it with them outside the relay (voice, Discord). It is the same for both of"
                                        + " you; if it differs, do not trust any unverified device.")))))
                .then(literal("devices")
                        .executes(c -> devices(c, null))
                        .then(argument("player", StringArgumentType.word())
                                .executes(c -> devices(c, StringArgumentType.getString(c, "player")))));
    }

    private static int devices(CommandContext<FabricClientCommandSource> c, String player) {
        RelayClient rc = manager.client();
        if (rc == null) return err(c, "not connected to the relay");
        CompletableFuture<UUID> uuid = player == null ? CompletableFuture.completedFuture(rc.uuid()) : manager.uuidOf(player);
        uuid.thenCompose(rc::lookup).whenComplete((p, t) -> {
            if (t != null) {
                manager.say(cause(t).getMessage());
                return;
            }
            StringBuilder sb = new StringBuilder(p.name()).append(p.devices().isEmpty() ? ": no devices on this relay" : ":");
            boolean unused = false;
            for (Pins.Decision d : p.devices()) {
                sb.append("\n  ").append(RelayClient.shortId(d.bundle().device()))
                        .append(d.trust() == dev.musheck.relay.core.Bundle.Trust.VERIFIED ? "  Mojang-verified" : "  NOT verified")
                        .append(d.accepted() ? ", used" : ", NOT used")
                        .append(d.note() == null ? "" : " (" + d.note() + ")");
                unused |= !d.accepted();
            }
            if (unused) {
                sb.append("\nTo use a device that is not verified: /relay verify ").append(p.name())
                        .append(", then /relay trust ").append(p.name()).append(" <device>");
            }
            manager.say(sb.toString());
        });
        return 1;
    }

    private static int withClient(CommandContext<FabricClientCommandSource> c,
                                  BiFunction<RelayClient, UUID, CompletableFuture<String>> action) {
        RelayClient rc = manager.client();
        if (rc == null) return err(c, "not connected to the relay");
        String name = StringArgumentType.getString(c, "player");
        manager.uuidOf(name).thenCompose(uuid -> action.apply(rc, uuid)).whenComplete((msg, t) ->
                manager.say(t != null ? cause(t).getMessage() : msg));
        return 1;
    }

    private static int setPrefer(CommandContext<FabricClientCommandSource> c, RelayConfig.Prefer p) {
        manager.config().prefer = p;
        manager.config().save();
        return say(c, p == RelayConfig.Prefer.RELAY
                ? "whispers go through the relay when the player is connected to it, otherwise in-game"
                : "whispers go in-game; the relay is only used when 2b2t does not deliver them");
    }

    private static Throwable cause(Throwable t) {
        return t instanceof CompletionException && t.getCause() != null ? t.getCause() : t;
    }

    private static int say(CommandContext<FabricClientCommandSource> c, String text) {
        c.getSource().sendFeedback(WhisperStyle.notice(text));
        return 1;
    }

    private static int err(CommandContext<FabricClientCommandSource> c, String text) {
        c.getSource().sendError(WhisperStyle.notice(text));
        return 0;
    }
}
