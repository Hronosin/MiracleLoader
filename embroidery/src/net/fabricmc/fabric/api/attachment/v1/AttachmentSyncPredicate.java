package net.fabricmc.fabric.api.attachment.v1;

import java.util.function.BiPredicate;
import net.minecraft.server.level.ServerPlayer;

/** Which players a synced attachment's value goes to, asked with its target and each player, as Fabric API's. */
@FunctionalInterface
public interface AttachmentSyncPredicate extends BiPredicate<AttachmentTarget, ServerPlayer> {

    static AttachmentSyncPredicate all() {
        return (target, player) -> true;
    }

    /** Only the player the value is attached to. */
    static AttachmentSyncPredicate targetOnly() {
        return (target, player) -> target == player;
    }

    /** Everyone but the player it's attached to. */
    static AttachmentSyncPredicate allButTarget() {
        return (target, player) -> target != player;
    }
}
