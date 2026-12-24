package net.fabricmc.fabric.api.entity;

import com.google.common.collect.MapMaker;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.scores.PlayerTeam;

import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a server player that isn't anyone, for a machine
 * to break, place and use things as a player would. It isn't in the player list, doesn't tick,
 * can't be hurt, sleep, ride, open screens, earn stats or advancements, and starts in survival;
 * what's sent to it goes nowhere. One per level and profile, kept while someone holds it.
 */
public class FakePlayer extends ServerPlayer {

    /** The default fake player's UUID (its name: {@code [Minecraft]}). */
    public static final UUID DEFAULT_UUID = UUID.fromString("41C82C87-7AfB-4024-BA57-13D2C99CAE77");
    private static final GameProfile DEFAULT_PROFILE = new GameProfile(DEFAULT_UUID, "[Minecraft]");
    private static final Map<FakePlayerKey, FakePlayer> FAKE_PLAYER_MAP = new MapMaker().weakValues().makeMap();

    /** The level's default fake player. */
    public static FakePlayer get(ServerLevel level) {
        return get(level, DEFAULT_PROFILE);
    }

    /** The level's fake player of this profile (a mod's own, to be told apart). */
    public static FakePlayer get(ServerLevel level, GameProfile profile) {
        Objects.requireNonNull(level, "Level may not be null.");
        Objects.requireNonNull(profile, "Game profile may not be null.");
        return FAKE_PLAYER_MAP.computeIfAbsent(new FakePlayerKey(level, profile), key -> new FakePlayer(key.level(), key.profile()));
    }

    @SuppressWarnings("this-escape")
    protected FakePlayer(ServerLevel level, GameProfile profile) {
        super(level.getServer(), level, profile, ClientInformation.createDefault());
        this.connection = new net.fabricmc.fabric.impl.event.interaction.FakePlayerPacketListener(this);
    }

    @Override
    public void tick() {
    }

    @Override
    public void updateOptions(ClientInformation information) {
    }

    @Override
    public void awardStat(Stat<?> stat, int amount) {
    }

    @Override
    public void resetStat(Stat<?> stat) {
    }

    @Override
    public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
        return true;
    }

    @Override
    public PlayerTeam getTeam() {
        return null;
    }

    @Override
    public boolean startSleeping(BlockPos pos) {
        return false;
    }

    @Override
    public boolean startRiding(Entity entity, boolean force, boolean sendEventAndTriggers) {
        return false;
    }

    @Override
    public void openTextEdit(SignBlockEntity sign, SignTextSlot slot) {
    }

    @Override
    public OptionalInt openMenu(MenuProvider provider) {
        return OptionalInt.empty();
    }

    @Override
    public void openHorseInventory(AbstractHorse horse, Container container) {
    }

    private record FakePlayerKey(ServerLevel level, GameProfile profile) {
    }
}
