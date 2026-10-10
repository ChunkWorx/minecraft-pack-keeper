/*
 * Pack Keeper - keeps a modpack's resource packs on without anyone's options.txt.
 * Copyright (C) 2026 Rusty Shackleford and nfx
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License
 * for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package com.nfx.packkeeper.gametest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The check through the real path, on the fixtures the build wrote into
 * {@code run/booth}: the game boots with an {@code options.txt} that has
 * the kept packs in the wrong order, the player's own pack beneath them
 * and the pack kept on top at the bottom, and one kept pack declaring an
 * old game version. At the title
 * screen the booth reads what the game selected, reads
 * the dirt and stone textures back through the resource manager to see
 * which pack painted them, photographs the pack screen, and writes one
 * {@code booth: PASS} or {@code booth: FAIL} line per check to the log,
 * which the build's gate reads. Active only under
 * {@code packkeeper.photobooth}.
 */
@EventBusSubscriber(modid = BoothMod.MOD_ID, value = Dist.CLIENT)
public final class PackBooth {
    private PackBooth() {}

    private static final Logger LOG = LoggerFactory.getLogger("Pack Keeper booth");
    private static final boolean ACTIVE = Boolean.getBoolean("packkeeper.photobooth");
    private static final boolean RELAUNCH = Boolean.getBoolean("packkeeper.relaunch");
    private static final List<String> EXPECTED = List.of(
            "vanilla", "mod_resources", "file/keeper-old", "file/keeper-base", "file/keeper-top.zip", "file/mine",
            "file/keeper-pinned.zip");
    private static final int RED = 0xFFFF0000;
    private static final int GREEN = 0xFF00FF00;
    private static final int CYAN = 0xFF00FFFF;

    private static int tick = 0;
    private static boolean checked = false;

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ACTIVE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!checked) {
            if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null) {
                return;
            }
            checked = true;
            check(mc);
            PackRepository repository = mc.getResourcePackRepository();
            mc.setScreen(new PackSelectionScreen(repository, r -> {}, mc.getResourcePackDirectory(),
                    Component.literal("Pack Keeper booth")));
            return;
        }
        tick++;
        if (tick == 20) {
            Screenshot.grab(mc.gameDirectory, "booth-pack-screen.png", mc.getMainRenderTarget(),
                    message -> LOG.info("booth: {}", message.getString()));
        }
        if (tick == 30) {
            if (!RELAUNCH) {
                // A real player's later adjustment, saved through Minecraft itself.
                mc.options.renderDistance().set(10);
                mc.options.entityDistanceScaling().set(0.75);
                mc.options.save();
            }
            mc.stop();
        }
    }

    private static void check(Minecraft mc) {
        verdict(RELAUNCH ? "relaunch keeps the player's later distance choices" : "first launch loads the one-time distance update",
                mc.options.renderDistance().get() == (RELAUNCH ? 10 : 24)
                        && mc.options.entityDistanceScaling().get() == (RELAUNCH ? 0.75 : 2.0),
                "render=" + mc.options.renderDistance().get() + " entity=" + mc.options.entityDistanceScaling().get());
        verdict("unrelated volume, brightness and keybind preferences survive",
                mc.options.getSoundSourceVolume(SoundSource.MASTER) == 0.0f
                        && Math.abs(mc.options.getSoundSourceVolume(SoundSource.MUSIC) - 0.37f) < 0.0001f
                        && mc.options.gamma().get() == 0.73
                        && mc.options.keyJump.saveString().equals("key.keyboard.j"),
                "master=" + mc.options.getSoundSourceVolume(SoundSource.MASTER)
                        + " music=" + mc.options.getSoundSourceVolume(SoundSource.MUSIC)
                        + " gamma=" + mc.options.gamma().get() + " jump=" + mc.options.keyJump.saveString());
        verdict("the original options backup is retained across launches",
                read(mc, "config/packkeeper/applied-options/booth-visibility-1/options.before.txt").contains("renderDistance:12\nentityDistanceScaling:1.0"),
                "original values are backed up");
        PackRepository repository = mc.getResourcePackRepository();
        List<String> selected = List.copyOf(repository.getSelectedIds());
        verdict("the selection is the kept packs in the modpack's order, the player's own above them, the pack kept on top above all",
                EXPECTED.equals(selected), "selected " + selected);
        Pack top = repository.getPack("file/keeper-top.zip");
        Pack base = repository.getPack("file/keeper-base");
        Pack mine = repository.getPack("file/mine");
        verdict("the kept packs are required and the player's own is not",
                top != null && top.isRequired() && base != null && base.isRequired() && mine != null && !mine.isRequired(),
                "top=" + describe(top) + " base=" + describe(base) + " mine=" + describe(mine));
        verdict("the kept packs are listed once each",
                repository.getAvailableIds().stream().filter(id -> id.startsWith("file/keeper")).count() == 4,
                "available " + repository.getAvailableIds());
        Pack old = repository.getPack("file/keeper-old");
        verdict("a kept pack for another game version stays where it is listed",
                old != null && !old.getCompatibility().isCompatible() && selected.indexOf("file/keeper-old") == 2
                        && mc.options.incompatibleResourcePacks.contains("file/keeper-old"),
                "old=" + describe(old) + " at " + selected.indexOf("file/keeper-old") + ", accepted " + mc.options.incompatibleResourcePacks);
        verdict("the absent pack is not selected and not invented",
                !selected.contains("file/keeper-absent.zip") && repository.getPack("file/keeper-absent.zip") == null,
                "available " + repository.getAvailableIds());
        verdict("the top kept pack paints dirt", pixel(mc, "textures/block/dirt.png") == RED,
                String.format("dirt pixel %08x", pixel(mc, "textures/block/dirt.png")));
        verdict("the player's own pack paints over the kept ones", pixel(mc, "textures/block/gravel.png") == GREEN,
                String.format("gravel pixel %08x", pixel(mc, "textures/block/gravel.png")));
        verdict("the pack kept on top paints over the player's own", pixel(mc, "textures/block/stone.png") == CYAN,
                String.format("stone pixel %08x", pixel(mc, "textures/block/stone.png")));
        Pack pinned = repository.getPack("file/keeper-pinned.zip");
        verdict("the pack kept on top is required and fixed",
                pinned != null && pinned.isRequired() && pinned.isFixedPosition(), "pinned=" + describe(pinned));
        // The player switches on another pack: the game slots it in where its own rule says, which must be beneath
        // the pack kept on top.
        Pack later = repository.getPack("file/mine-later");
        List<Pack> order = new ArrayList<>(repository.getSelectedPacks());
        int at = later == null ? -1 : later.getDefaultPosition().insert(order, later, Pack::selectionConfig, false);
        verdict("a pack switched on later goes beneath the pack kept on top",
                later != null && at >= 0 && at < order.indexOf(pinned), "inserted at " + at + " of " + order.stream().map(Pack::getId).toList());
        // The pack screen: nothing may move above the pack kept on top, and it can neither move nor be switched off.
        PackSelectionModel model = new PackSelectionModel(() -> {}, pack -> ResourceLocation.withDefaultNamespace("textures/misc/unknown_pack.png"),
                repository, r -> {});
        Map<String, PackSelectionModel.Entry> shown = new HashMap<>();
        model.getSelected().forEach(entry -> shown.put(entry.getId(), entry));
        PackSelectionModel.Entry mineEntry = shown.get("file/mine");
        PackSelectionModel.Entry pinnedEntry = shown.get("file/keeper-pinned.zip");
        verdict("on the pack screen nothing moves above the pack kept on top, nor can it be moved or switched off",
                mineEntry != null && !mineEntry.canMoveUp() && pinnedEntry != null && !pinnedEntry.canMoveDown() && !pinnedEntry.canMoveUp()
                        && !pinnedEntry.canUnselect(),
                "mine up=" + (mineEntry != null && mineEntry.canMoveUp()) + " pinned down=" + (pinnedEntry != null && pinnedEntry.canMoveDown())
                        + " off=" + (pinnedEntry != null && pinnedEntry.canUnselect()));
        verdict("the saved options carry the same order", EXPECTED.equals(mc.options.resourcePacks),
                "options " + mc.options.resourcePacks);
        verdict("a seed whose target was missing was put in place",
                read(mc, "shaderpacks/Booth.zip.txt").equals("SEEDED=1\n"), "read " + read(mc, "shaderpacks/Booth.zip.txt"));
        verdict("a seed whose target the player already had was left alone",
                read(mc, "config/booth-seeded.properties").equals("seeded=no, this is mine\n"), "read " + read(mc, "config/booth-seeded.properties"));
    }

    /** The file's text under the game folder, or the error. */
    private static String read(Minecraft mc, String path) {
        try {
            return java.nio.file.Files.readString(mc.gameDirectory.toPath().resolve(path));
        } catch (IOException e) {
            return "<" + e + ">";
        }
    }

    private static String describe(Pack pack) {
        return pack == null ? "absent" : (pack.isRequired() ? "required" : "optional");
    }

    /** The top-left pixel of the texture as the game now resolves it, or 0 if it cannot be read. */
    private static int pixel(Minecraft mc, String texture) {
        ResourceLocation location = ResourceLocation.withDefaultNamespace(texture);
        try (InputStream in = mc.getResourceManager().getResourceOrThrow(location).open()) {
            BufferedImage image = ImageIO.read(in);
            return image.getRGB(0, 0);
        } catch (IOException e) {
            LOG.error("booth: cannot read {}", texture, e);
            return 0;
        }
    }

    private static void verdict(String check, boolean passed, String detail) {
        if (passed) {
            LOG.info("booth: PASS {} ({})", check, detail);
        } else {
            LOG.error("booth: FAIL {} ({})", check, detail);
        }
    }
}
