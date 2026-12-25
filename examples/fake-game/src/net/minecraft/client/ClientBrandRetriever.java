package net.minecraft.client;

/** The client's brand, as the game's: what the loader says it runs. */
public class ClientBrandRetriever {
    public static final String VANILLA_BRAND = "vanilla";

    public static String getClientModName() {
        return VANILLA_BRAND;
    }
}
