/**
 * The MiracleToolChain library: everything you need, and several things you don't.
 *
 * <p>Every part comes in two names. The real one, and one for people who find the real one
 * unprofessional:
 * <ul>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Omens} / {@link io.github.hronosin.miracle.toolchain.Events}
 *       — things that happen: joins, jumps, chat, ticks, broken blocks, damage, deaths, the moments of the day.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Blessings} / {@link io.github.hronosin.miracle.toolchain.Tweaks}
 *       — well-known values with merge rules: jump power, speed, fall damage, damage taken.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Sermons} / {@link io.github.hronosin.miracle.toolchain.ChatCommands}
 *       — commands.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Commandments} / {@link io.github.hronosin.miracle.toolchain.Config}
 *       — settings files.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Proclamations} / {@link io.github.hronosin.miracle.toolchain.Notices}
 *       — overlay lines, titles, broadcasts, the same on every version.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Creation} / {@link io.github.hronosin.miracle.toolchain.Content}
 *       — new items, blocks and entities ({@link io.github.hronosin.miracle.toolchain.Being}), in creative tabs;
 *       block entities ({@link io.github.hronosin.miracle.toolchain.Shrine}, held by a
 *       {@link io.github.hronosin.miracle.toolchain.Sanctuary}, ticking with
 *       {@link io.github.hronosin.miracle.toolchain.Vigil}, an inventory in a
 *       {@link io.github.hronosin.miracle.toolchain.Reliquary}, synced by
 *       {@link io.github.hronosin.miracle.toolchain.Hallowed}); menus and their screens
 *       ({@link io.github.hronosin.miracle.toolchain.Vision}); fluids
 *       ({@link io.github.hronosin.miracle.toolchain.Spring}).</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Joshua} / {@link io.github.hronosin.miracle.toolchain.TickRate}
 *       — the whole game faster, slower or standing still for a while.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Telepathy} / {@link io.github.hronosin.miracle.toolchain.Networking}
 *       — messages between client and server, batched per tick, watched by the Inquisition.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Gestures} / {@link io.github.hronosin.miracle.toolchain.Keybinds}
 *       — keys in the controls screen.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Rosary} / {@link io.github.hronosin.miracle.toolchain.StateMachines}
 *       — state machines for anything, knowing nothing of the game; strung onto it, piece by piece, by
 *       {@link io.github.hronosin.miracle.toolchain.Beads} / {@link io.github.hronosin.miracle.toolchain.MachineBindings}.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Communion} / {@link io.github.hronosin.miracle.toolchain.Handshake}
 *       — comparing mods when a player joins, and turning mismatches away politely.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Scripture} / {@link io.github.hronosin.miracle.toolchain.Resources}
 *       — your jar's data and assets, loaded like the game's own.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Sacristy} / {@link io.github.hronosin.miracle.toolchain.ModData}
 *       — your mod's own data in files, per world and per game, in {@link io.github.hronosin.miracle.toolchain.Page}s.</li>
 *   <li>{@link io.github.hronosin.miracle.toolchain.Phylactery} / {@link io.github.hronosin.miracle.toolchain.Attachments}
 *       — data worn by entities, block entities, chunks and levels: saved, synced, kept through death as you say.</li>
 * </ul>
 *
 * <p>All of it is RGCT underneath, registered in your mod's name. Nothing is patched unless a
 * mod asks for it.
 */
package io.github.hronosin.miracle.toolchain;
