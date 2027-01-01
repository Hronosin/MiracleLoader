package net.minecraft.client.main;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Pantry;
import net.minecraft.world.level.Shelf;
import org.fakelib.Legacy;

/**
 * Stand-in for the real client entry point, so the loader can be tested without shipping
 * Mojang's jar. Same class name the real 26.x client uses.
 */
public class Main {
    public static void main(String[] args) {
        System.out.println("[FakeMinecraft] starting, args=" + String.join(" ", args));
        net.minecraft.client.gui.screens.TitleScreen title = new net.minecraft.client.gui.screens.TitleScreen();
        // opened, resized to the same, then narrower and lower: 854x480 at scale 2 is 427x240
        for (int[] size : new int[][] {{640, 360}, {640, 360}, {427, 240}, {320, 240}, {427, 200}}) {
            title.resize(size[0], size[1]);
            System.out.println("[FakeMinecraft] title screen " + size[0] + "x" + size[1]);
            title.extractRenderState(new net.minecraft.client.gui.GuiGraphicsExtractor(size[0], size[1]));
            System.out.println("[FakeMinecraft] " + size[0] + "x" + size[1] + " copyright at " + title.copyright.getX() + "," + title.copyright.getY());
        }
        net.minecraft.client.gui.screens.TitleScreen again = new net.minecraft.client.gui.screens.TitleScreen();
        again.resize(640, 360);
        System.out.println("[FakeMinecraft] title screen again");
        again.extractRenderState(new net.minecraft.client.gui.GuiGraphicsExtractor(640, 360));
        System.out.println("[FakeMinecraft] brand=" + net.minecraft.client.ClientBrandRetriever.getClientModName()
                + "/" + new net.minecraft.server.MinecraftServer().getServerModName());
        Player steve = new Player("Steve");
        steve.jumpFromGround();
        System.out.println("[FakeMinecraft] score=" + steve.getScore());
        Player nobody = new Player("");
        System.out.println("[FakeMinecraft] nobody score=" + nobody.getScore());
        System.out.println("[FakeMinecraft] ticks=" + Player.ticks());
        System.out.println("[FakeMinecraft] jumpPower=" + steve.getJumpPower());
        steve.damage(10f, "zombie");
        steve.explode();
        System.out.println("[FakeMinecraft] moved=" + steve.move(2L, 0.5, false, 'x'));
        System.out.println("[FakeMinecraft] healed=" + steve.heal(5));
        System.out.println("[FakeMinecraft] hp=" + steve.hurt(15));
        System.out.println("[FakeMinecraft] motd=" + Player.motd());
        System.out.println("[FakeMinecraft] title=" + steve.title());
        System.out.println("[FakeMinecraft] badge=" + steve.badge());
        System.out.println("[FakeMinecraft] status=" + steve.status());
        System.out.println("[FakeMinecraft] describe=" + steve.describe());
        System.out.println("[FakeMinecraft] secret=" + steve.secret());
        System.out.println("[FakeMinecraft] legacy=" + Legacy.shout("steve") + " " + Legacy.Inner.shout("alex")
                + " game=" + "herobrine".toUpperCase());
        Shelf shelf = new Shelf("alex");
        System.out.println("[FakeMinecraft] shelf=" + shelf.item(0) + "," + shelf.item(2) + " weight=" + shelf.weigh()
                + " label=" + shelf.label() + " sound=" + shelf.sound() + " biggest=" + shelf.biggest(3, 7)
                + " shout=" + shelf.shout());
        Pantry pantry = new Pantry();
        System.out.println("[FakeMinecraft] pantry=" + pantry.stock(3) + " count=" + pantry.count("figs") + " secret=" + pantry.reveal());
        System.out.println("[FakeMinecraft] pantry bag=" + pantry.bag("figs") + " box=" + pantry.box());
        System.out.println("[FakeMinecraft] pantry shelf=" + pantry.shelf(3));
        System.out.println("[FakeMinecraft] pantry jars=" + pantry.jars() + " lids=" + pantry.lids());
        System.out.println("[FakeMinecraft] pantry tag=" + pantry.tag() + " stamp=" + stampOf(pantry));
        System.out.println("[FakeMinecraft] pantry crate=" + pantry.crate());
        System.out.println("[FakeMinecraft] pantry tins=" + pantry.tins());
        System.out.println("[FakeMinecraft] pantry pail=" + pantry.pail());
        System.out.println("[FakeMinecraft] pantry sort=" + pantry.sort());
        System.out.println("[FakeMinecraft] pantry loud=" + loudOf(pantry));
        System.out.println("[FakeMinecraft] pantry sniff=" + pantry.sniff("figs") + "," + pantry.sniff(4) + " loose=" + pantry.loose(5)
                + "/" + pantry.loose(null) + " parcel=" + pantry.parcel(3));
        System.out.println("[FakeMinecraft] pantry tour=" + pantry.tour(java.util.List.of("hall", "attic")) + " quota=" + pantry.quota(2)
                + " report=" + pantry.report() + " " + pantry.shelfLife() + " " + pantry.shelfTag());
        // constructors calling one another, and a new of the same constructor
        System.out.println("[FakeMinecraft] crock=" + new net.minecraft.world.level.Crock() + " " + new net.minecraft.world.level.Crock("fig")
                + " copy=" + new net.minecraft.world.level.Crock("fig").copy());
        // what a class mixin's methods are: the class's own, past an interface's default and a superclass's method
        System.out.println("[FakeMinecraft] larder=" + new net.minecraft.world.level.Scullery().tally() + " "
                + new net.minecraft.world.level.Buttery().tally());
        java.util.function.Function<Object, String> show = String::valueOf;     // a method reference made
        System.out.println("[FakeMinecraft] shown=" + show.apply(42));
        System.out.println("[FakeMinecraft] done");
    }

    /** A default method a mod grafted onto the game's interface, if any: "-" without. */
    private static String loudOf(Object o) {
        try {
            return String.valueOf(o.getClass().getMethod("shelf$loud").invoke(o));
        } catch (ReflectiveOperationException e) {
            return "-";
        }
    }

    /** What a mod's interface on the pantry says, if one is there (the game doesn't know it). */
    private static String stampOf(Object o) {
        try {
            return String.valueOf(o.getClass().getMethod("stamp").invoke(o));
        } catch (ReflectiveOperationException e) {
            return "-";
        }
    }
}
