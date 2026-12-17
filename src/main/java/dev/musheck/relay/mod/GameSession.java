package dev.musheck.relay.mod;

import dev.musheck.relay.core.MojangKeys;
import dev.musheck.relay.core.RelayClient;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.world.entity.player.ProfileKeyPair;
import net.minecraft.world.entity.player.ProfilePublicKey;

/**
 * The player's own Minecraft session. The access token is only ever handed to the game's
 * own Mojang client library (the same call the game makes when joining a server).
 */
final class GameSession implements RelayClient.Session {
    private final Minecraft mc;
    private final User user;

    GameSession(Minecraft mc) {
        this.mc = mc;
        this.user = mc.getUser();
    }

    @Override
    public UUID uuid() {
        return user.getProfileId();
    }

    @Override
    public String name() {
        return user.getName();
    }

    @Override
    public void joinServer(String serverId) throws Exception {
        //? if >=1.21.9 {
        mc.services().sessionService().joinServer(user.getProfileId(), user.getAccessToken(), serverId);
        //?} else
        /*mc.getMinecraftSessionService().joinServer(user.getProfileId(), user.getAccessToken(), serverId);*/
    }

    @Override
    public Optional<MojangKeys.PlayerCertificate> certificate() {
        try {
            Optional<ProfileKeyPair> pair = mc.getProfileKeyPairManager().prepareKeyPair().get(15, TimeUnit.SECONDS);
            return pair.map(p -> {
                ProfilePublicKey.Data d = p.publicKey().data();
                return new MojangKeys.PlayerCertificate(p.privateKey(), d.key().getEncoded(), d.expiresAt().toEpochMilli(), d.keySignature());
            });
        } catch (Exception e) {
            RelayMod.LOG.warn("no Mojang profile key: {}", e.toString());
            return Optional.empty();
        }
    }
}
