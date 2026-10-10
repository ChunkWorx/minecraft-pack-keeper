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

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipFile;

/**
 * A real modpack's trial (the {@code packTrial} run): the game boots on
 * whatever is in {@code run/trial}, and at the title screen this checks
 * that every pack {@code config/packkeeper.json} lists is selected, in the
 * listed order, and required, and that the ones it keeps on top are the
 * top of the selection. One {@code trial: PASS} or {@code trial:
 * FAIL} line per check; a photo of the pack screen; then it quits.
 */
@EventBusSubscriber(modid = BoothMod.MOD_ID, value = Dist.CLIENT)
public final class PackTrial {
    private PackTrial() {}

    private static final Logger LOG = LoggerFactory.getLogger("Pack Keeper trial");
    private static final boolean ACTIVE = Boolean.getBoolean("packkeeper.trial");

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
            mc.setScreen(new PackSelectionScreen(mc.getResourcePackRepository(), r -> {},
                    mc.getResourcePackDirectory(), Component.literal("Pack Keeper trial")));
            return;
        }
        tick++;
        if (tick == 30) {
            Screenshot.grab(mc.gameDirectory, "trial-pack-screen.png", mc.getMainRenderTarget(),
                    message -> LOG.info("trial: {}", message.getString()));
        }
        if (tick == 40) {
            mc.stop();
        }
    }

    private static void check(Minecraft mc) {
        List<String> listed = listed(mc, "resource_packs");
        List<String> onTop = listed(mc, "on_top");
        List<String> expected = new ArrayList<>(listed);
        Collections.reverse(expected);
        expected.replaceAll(name -> "file/" + name);
        PackRepository repository = mc.getResourcePackRepository();
        List<String> selected = List.copyOf(repository.getSelectedIds());
        List<String> ours = selected.stream().filter(expected::contains).toList();
        verdict("every listed pack is selected", ours.size() == expected.size(),
                "listed " + expected.size() + ", selected " + ours.size() + "; selected " + selected);
        verdict("the listed packs are in the listed order", ours.equals(expected), "found " + ours);
        List<String> optional = expected.stream().filter(id -> {
            Pack pack = repository.getPack(id);
            return pack == null || !pack.isRequired();
        }).toList();
        verdict("every listed pack is required", optional.isEmpty(), "not required: " + optional);
        List<String> top = new ArrayList<>(onTop);
        Collections.reverse(top);
        top.replaceAll(name -> "file/" + name);
        List<String> highest = selected.subList(Math.max(0, selected.size() - top.size()), selected.size());
        verdict("the packs kept on top are the top of the selection, required", highest.equals(top)
                && top.stream().allMatch(id -> repository.getPack(id) != null && repository.getPack(id).isRequired()),
                "kept on top " + top + ", top of the selection " + highest);
        for (String name : onTop) {
            wins(mc, repository.getPack("file/" + name));
        }
        LOG.info("trial: {} packs available, {} selected: {}", repository.getAvailableIds().size(),
                selected.size(), selected);
    }

    /** effects: returns every asset the pack at {@code path} (a zip or a folder) carries, as namespace:path */
    private static List<String> carried(Path path) throws IOException {
        List<String> out = new ArrayList<>();
        if (Files.isDirectory(path)) {
            Path assets = path.resolve("assets");
            if (Files.isDirectory(assets)) {
                try (var walk = Files.walk(assets)) {
                    walk.filter(Files::isRegularFile).forEach(f -> out.add(asset(assets.relativize(f).toString().replace('\\', '/'))));
                }
            }
        } else {
            try (ZipFile zip = new ZipFile(path.toFile())) {
                zip.stream().filter(e -> !e.isDirectory() && e.getName().startsWith("assets/"))
                        .forEach(e -> out.add(asset(e.getName().substring("assets/".length()))));
            }
        }
        return out;
    }

    /** effects: returns {@code namespace/path} as {@code namespace:path} */
    private static String asset(String relative) {
        int slash = relative.indexOf('/');
        return relative.substring(0, slash) + ":" + relative.substring(slash + 1);
    }

    /** Files the game merges across packs rather than takes from the top one: judged by what they define instead. */
    private static boolean merged(String path) {
        return path.equals("sounds.json") || path.startsWith("lang/") || path.startsWith("atlases/") || path.startsWith("font/");
    }

    /**
     * A pack kept on top is seen and heard as it ships, whatever lies beneath it (D-0005): every file it carries
     * resolves to it, and every sound event its sounds.json replaces plays its sounds.
     */
    private static void wins(Minecraft mc, Pack pack) {
        if (pack == null) {
            verdict("a pack kept on top is there", false, "absent");
            return;
        }
        List<String> lost = new ArrayList<>();
        List<String> files = new ArrayList<>();
        JsonObject sounds = null;
        try (PackResources resources = pack.open()) {
            files.addAll(carried(mc.getResourcePackDirectory().resolve(pack.getId().substring("file/".length()))));
            for (String file : files) {
                ResourceLocation location = ResourceLocation.parse(file);
                if (merged(location.getPath())) {
                    continue;
                }
                String from = mc.getResourceManager().getResource(location).map(Resource::sourcePackId).orElse("nothing");
                if (!from.equals(pack.getId())) {
                    lost.add(file + " from " + from);
                }
            }
            var supplier = resources.getResource(PackType.CLIENT_RESOURCES, ResourceLocation.withDefaultNamespace("sounds.json"));
            if (supplier != null) {
                try (Reader reader = new java.io.InputStreamReader(supplier.get())) {
                    sounds = new Gson().fromJson(reader, JsonObject.class);
                }
            }
        } catch (IOException | RuntimeException e) {
            verdict("a pack kept on top can be read", false, pack.getId() + ": " + e);
            return;
        }
        verdict(pack.getId() + ": every file it carries is the one the game uses", lost.isEmpty() && !files.isEmpty(),
                files.size() + " files" + (lost.isEmpty() ? "" : "; taken from below: " + lost));
        if (sounds != null) {
            List<String> wrong = new ArrayList<>();
            for (var event : sounds.entrySet()) {
                JsonObject definition = event.getValue().getAsJsonObject();
                if (!definition.has("replace") || !definition.get("replace").getAsBoolean()) {
                    continue;
                }
                List<String> want = new ArrayList<>();
                definition.getAsJsonArray("sounds").forEach(e -> want.add(ResourceLocation.parse(e.isJsonObject()
                        ? e.getAsJsonObject().get("name").getAsString() : e.getAsString()).toString()));
                var heard = mc.getSoundManager().getSoundEvent(ResourceLocation.parse(event.getKey()));
                String got = heard == null ? "nothing" : heard.getSound(RandomSource.create()).getLocation().toString();
                if (!want.contains(got)) {
                    wrong.add(event.getKey() + " plays " + got);
                }
            }
            verdict(pack.getId() + ": every sound it replaces is the one heard", wrong.isEmpty(),
                    sounds.size() + " event(s)" + (wrong.isEmpty() ? "" : "; " + wrong));
        }
    }

    /** The names {@code config/packkeeper.json} lists under {@code key}, first on top; none if it lists none. */
    private static List<String> listed(Minecraft mc, String key) {
        try (Reader reader = Files.newBufferedReader(mc.gameDirectory.toPath().resolve("config/packkeeper.json"))) {
            JsonObject json = new Gson().fromJson(reader, JsonObject.class);
            List<String> names = new ArrayList<>();
            if (json.has(key)) {
                json.getAsJsonArray(key).forEach(e -> names.add(e.getAsString()));
            }
            return names;
        } catch (IOException | RuntimeException e) {
            LOG.error("trial: FAIL cannot read config/packkeeper.json", e);
            return List.of();
        }
    }

    private static void verdict(String check, boolean passed, String detail) {
        if (passed) {
            LOG.info("trial: PASS {} ({})", check, detail);
        } else {
            LOG.error("trial: FAIL {} ({})", check, detail);
        }
    }
}
