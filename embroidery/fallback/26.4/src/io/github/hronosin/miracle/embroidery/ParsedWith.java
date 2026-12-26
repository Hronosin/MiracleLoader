package io.github.hronosin.miracle.embroidery;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.ParseContext;
import net.minecraft.commands.arguments.ValidationWrapper;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.storage.loot.Validatable;

/**
 * 26.4: Fabric API's ExtendedParseContext, a parse context with its owner's permission context
 * (what ParseContext.of gives, on Fabric).
 */
public record ParsedWith(ParseContext context, PermissionContext permissionContext) implements ParseContext, PermissionContextOwner {

    static Object wrap(Object parse, Object owner) {
        return new ParsedWith((ParseContext) parse, ((PermissionContextOwner) owner).getPermissionContext());
    }

    @Override
    public HolderGetter.Provider holderGetters() {
        return context.holderGetters();
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return context.enabledFeatures();
    }

    @Override
    public <T extends Validatable> ValidationWrapper<T> getOrCreateValidationWrapper(Holder<T> holder, ContextKeySet keys)
            throws CommandSyntaxException {
        return context.getOrCreateValidationWrapper(holder, keys);
    }

    @Override
    public PermissionSet permissions() {
        return context.permissions();
    }

    @Override
    public PermissionContext getPermissionContext() {
        return permissionContext;
    }

    /** The client's part, apart so a server never loads it. */
    static final class Client {
        /** The client's suggestions: its player's, or (none yet) the user's with the context's level. */
        static PermissionContext of(Object suggestions) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null) {
                return ((PermissionContextOwner) minecraft.player).getPermissionContext();
            }
            return new Warrants.Custom(minecraft.getUser().getProfileId(), PermissionContext.Type.PLAYER,
                    Warrants.levelOf(((ParseContext) suggestions).permissions()));
        }
    }
}
