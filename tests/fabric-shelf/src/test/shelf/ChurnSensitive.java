package test.shelf;

/**
 * A mod's interface its abstract mixin implements only partly, as Iris's MixinBufferBuilder does
 * BlockSensitiveBufferBuilder: beginBlock and endBlock written, overrideBlock, restoreBlock and
 * ignoreMidBlock left to nobody. Mixin says nothing about the two here; neither does RGCT (1.44).
 */
public interface ChurnSensitive {
    String shelfmod$turn();

    void shelfmod$override(int block);

    void shelfmod$restore();
}
