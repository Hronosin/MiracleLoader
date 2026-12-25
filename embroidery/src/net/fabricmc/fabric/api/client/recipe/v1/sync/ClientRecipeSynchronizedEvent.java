package net.fabricmc.fabric.api.client.recipe.v1.sync;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.recipe.v1.sync.SynchronizedRecipes;
import net.minecraft.client.Minecraft;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the server's recipes reached the client (those of
 * the serializers mods asked to sync), on the client's thread.
 */
@FunctionalInterface
public interface ClientRecipeSynchronizedEvent {

    Event<ClientRecipeSynchronizedEvent> EVENT = EventFactory.create(ClientRecipeSynchronizedEvent.class);

    void onRecipesSynchronized(Minecraft client, SynchronizedRecipes recipes);
}
