package test.shelf.off;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;
import org.spongepowered.asm.util.Annotations;

import java.util.List;
import java.util.Set;

/**
 * A config plugin keeping one of its two mixins out, the way FerriteCore's do: by asking whether classes
 * exist; and the way conditional-mixin's does (More Culling's), by reading each mixin's {@link Needs}
 * off its class through Mixin's service and Annotations, the versions by Fabric's VersionPredicate.
 */
public final class OffPlugin implements IMixinConfigPlugin {
    @Override
    public void onLoad(String mixinPackage) {
        System.out.println("[shelfmod] plugin loaded for " + mixinPackage + ": shelf " + has("net.minecraft.world.level.Shelf")
                + ", lithium " + has("net.caffeinemc.mods.lithium.common.LithiumMod"));
        // Fabric's predicates, as its VersionPredicateParser reads them (a probe on Fabric Loader 0.20.1 said the same)
        StringBuilder b = new StringBuilder();
        for (String[] p : new String[][] {{"2.0.x", "2.0.5"}, {"~1.2.3", "1.3.0"}, {"^1.2.3", "2.0.0-beta.1"}, {">=1.2 <2", "1.9.9"}, {"*", "x"}}) {
            try {
                VersionPredicate vp = VersionPredicate.parse(p[0]);
                b.append(" ").append(p[0]).append(" on ").append(p[1]).append(": ")
                        .append(vp.test(net.fabricmc.loader.api.Version.parse(p[1]))).append(" ").append(vp.getTerms().size())
                        .append(" ").append(vp.getInterval().getMin()).append(vp.getInterval().isMinInclusive() ? "[" : "(")
                        .append(" ").append(vp.getInterval().getMax()).append(vp.getInterval().isMaxInclusive() ? "]" : ")").append(";");
            } catch (net.fabricmc.loader.api.VersionParsingException e) {
                b.append(" ").append(e);
            }
        }
        System.out.println("[shelfmod] predicates:" + b);
    }

    private static boolean has(String cls) {
        try {
            MixinService.getService().getBytecodeProvider().getClassNode(cls);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        try {
            ClassNode node = MixinService.getService().getBytecodeProvider().getClassNode(mixinClassName);
            AnnotationNode needs = Annotations.getVisible(node, Needs.class);
            String id = Annotations.getValue(needs, "value");
            String versions = Annotations.getValue(needs, "versions", Needs.class);
            boolean ok = id != null && FabricLoader.getInstance().getModContainer(id)
                    .map(c -> test(versions, c.getMetadata().getVersion())).orElse(false);
            System.out.println("[shelfmod] plugin: " + mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1) + " needs " + id
                    + " " + versions + ": " + ok);
            return ok;
        } catch (Exception e) {
            System.out.println("[shelfmod] plugin: " + mixinClassName + " unread: " + e);
            return false;
        }
    }

    private static boolean test(String versions, net.fabricmc.loader.api.Version v) {
        try {
            return VersionPredicate.parse(versions).test(v);
        } catch (net.fabricmc.loader.api.VersionParsingException e) {
            return false;
        }
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
