package net.fabricmc.fabric.api.transfer.v1.storage.base;

/** Miracle Embroidery's stand-in for Fabric API's: a resource, and how much of it. */
public record ResourceAmount<T>(T resource, long amount) {
}
