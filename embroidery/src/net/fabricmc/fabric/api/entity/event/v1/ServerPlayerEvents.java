package net.fabricmc.fabric.api.entity.event.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerPlayer;

/** Miracle Embroidery's stand-in for Fabric API's: a server player's life. */
public final class ServerPlayerEvents {

    /** A player is made anew (respawn, back from the End) from the old one: copy what's yours over. */
    public static final Event<CopyFrom> COPY_FROM = EventFactory.createArrayBacked(CopyFrom.class,
            callbacks -> (oldPlayer, newPlayer, alive) -> {
                for (CopyFrom c : callbacks) {
                    c.copyFromPlayer(oldPlayer, newPlayer, alive);
                }
            });

    /** A player respawned (or came back from the End): the old object and the new one. */
    public static final Event<AfterRespawn> AFTER_RESPAWN = EventFactory.createArrayBacked(AfterRespawn.class,
            callbacks -> (oldPlayer, newPlayer, alive) -> {
                for (AfterRespawn c : callbacks) {
                    c.afterRespawn(oldPlayer, newPlayer, alive);
                }
            });

    /** A player joined the server, and is in its level. */
    public static final Event<Join> JOIN = EventFactory.createArrayBacked(Join.class,
            callbacks -> player -> {
                for (Join c : callbacks) {
                    c.onJoin(player);
                }
            });

    /** A player is leaving the server, still in its level. */
    public static final Event<Leave> LEAVE = EventFactory.createArrayBacked(Leave.class,
            callbacks -> player -> {
                for (Leave c : callbacks) {
                    c.onLeave(player);
                }
            });

    /**
     * Whether a player hurt to death dies (a totem asked after): the first listener to say no
     * keeps them from dying, at whatever health they're left with.
     */
    public static final Event<AllowDeath> ALLOW_DEATH = EventFactory.createArrayBacked(AllowDeath.class,
            callbacks -> (player, source, amount) -> {
                for (AllowDeath c : callbacks) {
                    if (!c.allowDeath(player, source, amount)) {
                        return false;
                    }
                }
                return true;
            });

    static {
        // a player's death is a living entity's: asked there (Fabric's own listener)
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> entity instanceof ServerPlayer p
                ? ALLOW_DEATH.invoker().allowDeath(p, source, amount) : true);
    }

    private ServerPlayerEvents() {
    }

    @FunctionalInterface
    public interface CopyFrom {
        void copyFromPlayer(ServerPlayer oldPlayer, ServerPlayer newPlayer, boolean alive);
    }

    @FunctionalInterface
    public interface AfterRespawn {
        void afterRespawn(ServerPlayer oldPlayer, ServerPlayer newPlayer, boolean alive);
    }

    @FunctionalInterface
    public interface Join {
        void onJoin(ServerPlayer player);
    }

    @FunctionalInterface
    public interface Leave {
        void onLeave(ServerPlayer player);
    }

    @FunctionalInterface
    public interface AllowDeath {
        boolean allowDeath(ServerPlayer player, net.minecraft.world.damagesource.DamageSource damageSource, float damageAmount);
    }
}
