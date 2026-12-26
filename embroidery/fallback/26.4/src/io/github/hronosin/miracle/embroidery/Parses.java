package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.minecraft.commands.ParseContext;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import net.minecraft.util.Util;

/**
 * 26.4: parse contexts hold permissions too (Fabric API's ParseContext, ServerPlayerSuggestionContext
 * and ClientSuggestionContext mixins); one Fabric's way wraps another with its owner's context.
 */
final class Parses {

    static PermissionContext other(Object owner) {
        if (owner instanceof ParsedWith w) {
            return w.permissionContext();
        }
        if (owner instanceof ServerPlayerSuggestionContext s) {
            return ((PermissionContextOwner) s.entity()).getPermissionContext();
        }
        if (owner.getClass().getName().equals("net.minecraft.client.multiplayer.ClientSuggestionContext")) {
            return ParsedWith.Client.of(owner);
        }
        if (owner instanceof ParseContext p) {
            return new Warrants.Custom(Util.NIL_UUID, PermissionContext.Type.OTHER, Warrants.levelOf(p.permissions()));
        }
        return null;
    }
}
