package com.tamikip.atlasverify;

import com.tamikip.atlas.*;
import com.tamikip.atlas.client.*;
import com.tamikip.atlas.data.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

final class DatapackVerification {
    private final Minecraft mc = Minecraft.getInstance();
    private int step, ticks, delay, checks;
    private CompletableFuture<?> pending;
    private Path pack;
    DatapackVerification(int checks) { this.checks = checks; NeoForge.EVENT_BUS.addListener(this::tick); }
    private void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); checks++; System.out.println("DATAPACK_PASS " + message); }
    private ServerPlayer player() { return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()); }
    private String id(String name) { return "quest_examples:" + name; }
    private AncientQuest state(String name) { return QuestService.data(player().serverLevel()).get(player().getUUID(), id(name)); }
    private void request(String name) { QuestService.handle(player(), new QuestPackets.Request(id(name), true)); }
    private void detect(String name) { QuestTasks.detect(player(), QuestDefinitions.all.get(id(name)), state(name)); }
    private void completed(String name) { check(state(name).stage() == AncientQuest.COMPLETE, name + " completes on server"); }
    private void write(String name, String json) {
        try { Files.writeString(pack.resolve("data/quest_examples/traveler_atlas/quests/" + name + ".json"), json); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private void reload() {
        var server = mc.getSingleplayerServer();
        pending = server.submit(() -> {
            server.getPackRepository().reload(); var selected = new ArrayList<>(server.getPackRepository().getSelectedIds());
            if (!selected.contains("file/quest-examples")) selected.add("file/quest-examples");
            return server.reloadResources(selected);
        }).thenCompose(future -> future);
    }
    private void tests() {
        var p = player(); var inventory = p.getInventory(); inventory.clearContent();
        request("deliver_logs"); check(state("deliver_logs").stage() == AncientQuest.AVAILABLE, "Server rejects locked prerequisite");
        request("gather_logs"); inventory.setItem(0, new ItemStack(Items.OAK_LOG, 3)); inventory.setItem(1, new ItemStack(Items.BIRCH_LOG, 2)); inventory.setItem(2, new ItemStack(Items.STONE, 10));
        detect("gather_logs"); check(state("gather_logs").progress() == 5 && inventory.getItem(0).getCount() == 3, "Tag detection counts mixed logs without consuming");
        inventory.setItem(1, ItemStack.EMPTY); detect("gather_logs"); check(state("gather_logs").progress() == 3, "Inventory detection decreases before completion");
        inventory.setItem(1, new ItemStack(Items.BIRCH_LOG, 5)); detect("gather_logs"); completed("gather_logs");
        request("deliver_logs"); inventory.getItem(1).shrink(1); request("deliver_logs");
        check(state("deliver_logs").progress() == 7 && inventory.getItem(0).isEmpty() && inventory.getItem(2).getCount() == 10, "Partial submission consumes only matching items");
        inventory.setItem(0, new ItemStack(Items.OAK_LOG, 3)); request("deliver_logs"); completed("deliver_logs");
        check(inventory.getItem(0).getCount() == 2 && inventory.countItem(Items.EMERALD) == 2, "Submission caps at remaining amount and grants configured reward");
        int xp = QuestTasks.experience(p); request("deliver_logs");
        check(inventory.countItem(Items.EMERALD) == 2 && QuestTasks.experience(p) == xp && inventory.getItem(0).getCount() == 2, "Repeated request neither consumes nor rewards twice");
        var store = QuestService.data(p.serverLevel()); var restored = QuestService.Progress.load(store.save(new CompoundTag(), p.registryAccess()), p.registryAccess());
        check(restored.get(p.getUUID(), id("deliver_logs")).stage() == AncientQuest.COMPLETE, "Per-quest completion survives NBT round trip");
        check(restored.get(UUID.randomUUID(), id("deliver_logs")).stage() == AncientQuest.AVAILABLE, "Player progress is isolated");
        var legacy = new CompoundTag(); var rows = new ListTag(); var row = new CompoundTag(); row.putUUID("id", p.getUUID()); row.putInt("stage", AncientQuest.ACTIVE); row.putInt("y", -37); row.putLong("origin", 91); rows.add(row); legacy.put("players", rows);
        var migrated = QuestService.Progress.load(legacy, p.registryAccess()).get(p.getUUID());
        check(migrated.stage() == AncientQuest.ACTIVE && migrated.y() == -37 && migrated.origin() == 91, "Version 0.8 ancient-city save migrates with target intact");
        request("water"); inventory.setItem(0, new ItemStack(Items.WATER_BUCKET)); request("water"); completed("water");
        check(inventory.getItem(0).is(Items.BUCKET), "Fluid submission leaves empty container");
        request("energy"); var battery = new ItemStack(Items.REDSTONE); var energyTag = new CompoundTag(); energyTag.putInt("verify_energy", 12000);
        net.minecraft.world.item.component.CustomData.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, battery, energyTag); inventory.setItem(0, battery);
        request("energy"); completed("energy"); check(battery.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getInt("verify_energy") == 2000, "Energy submission extracts exact remaining FE");
        p.setExperienceLevels(0); p.setExperiencePoints(0); p.giveExperiencePoints(120);
        request("experience"); detect("experience"); completed("experience"); check(QuestTasks.experience(p) == 120, "XP detection preserves points");
        request("donate_experience"); request("donate_experience"); completed("donate_experience"); check(QuestTasks.experience(p) == 100, "XP submission deducts points");
        request("confirm"); request("confirm"); completed("confirm");
        request("hunt"); var zombie = new net.minecraft.world.entity.monster.Zombie(p.serverLevel());
        for (int i = 0; i < 3; i++) QuestTasks.killed(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(zombie, p.damageSources().playerAttack(p)));
        completed("hunt");
        request("mine");
        for (int i = 0; i < 10; i++) QuestTasks.broken(new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(p.serverLevel(), p.blockPosition(), Blocks.STONE.defaultBlockState(), p));
        completed("mine");
        request("craft_stat"); p.awardStat(net.minecraft.stats.Stats.ITEM_CRAFTED.get(Items.CRAFTING_TABLE), 1); detect("craft_stat"); completed("craft_stat");
        request("advancement"); var advancement = p.server.getAdvancements().get(ResourceLocation.parse("minecraft:story/mine_stone"));
        for (String criterion : advancement.value().criteria().keySet()) p.getAdvancements().award(advancement, criterion);
        detect("advancement"); completed("advancement");
        request("camp"); detect("camp"); check(state("camp").stage() == AncientQuest.ACTIVE, "Position task does not complete far away");
        request("local_position"); detect("local_position"); completed("local_position");
        request("local_biome"); detect("local_biome"); completed("local_biome");
        request("local_dimension"); detect("local_dimension"); completed("local_dimension");
        p.setYRot(0); p.setXRot(0); var eye = BlockPos.containing(p.getEyePosition());
        for (int z = 0; z <= 4; z++) for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) p.serverLevel().setBlockAndUpdate(eye.offset(x, y, z), Blocks.AIR.defaultBlockState());
        var table = eye.offset(0, 0, 3); p.serverLevel().setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState());
        request("inspect_block"); detect("inspect_block"); completed("inspect_block");
        request("interact");
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(table), net.minecraft.core.Direction.NORTH, table, false);
        QuestTasks.interacted(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(p, net.minecraft.world.InteractionHand.MAIN_HAND, table, hit)); completed("interact");
        var cow = new net.minecraft.world.entity.animal.Cow(net.minecraft.world.entity.EntityType.COW, p.serverLevel());
        cow.setPos(p.getX(), p.getY() + 1, p.getZ() + 2); p.serverLevel().addFreshEntity(cow);
        request("inspect"); p.serverLevel().setBlockAndUpdate(eye.offset(0, 0, 1), Blocks.STONE.defaultBlockState());
        detect("inspect"); check(state("inspect").stage() == AncientQuest.ACTIVE, "Entity observation does not see through walls");
        p.serverLevel().setBlockAndUpdate(eye.offset(0, 0, 1), Blocks.AIR.defaultBlockState());
        detect("inspect"); completed("inspect"); cow.discard();
        request("custom_command");
        try {
            var commands = p.server.getCommands().getDispatcher();
            String command = "travelerquest progress " + p.getGameProfile().getName() + " quest_examples:custom_command 1";
            try { commands.execute(command, p.createCommandSourceStack().withPermission(0)); throw new AssertionError("Unauthorized custom command"); }
            catch (com.mojang.brigadier.exceptions.CommandSyntaxException expected) { check(true, "Custom progress command requires operator permission"); }
            commands.execute(command, p.createCommandSourceStack().withPermission(2)); completed("custom_command");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new RuntimeException(e); }
    }
    private void tick(ClientTickEvent.Post event) {
        if (step >= 8) return;
        if (++ticks > 3600) throw new AssertionError("Datapack verification timeout");
        if (pending != null) { if (!pending.isDone()) return; pending.join(); pending = null; delay = 10; }
        if (delay-- > 0) return;
        switch (step) {
            case 0 -> {
                pack = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).resolve("datapacks/quest-examples");
                Path source = Path.of("../../examples/quest-examples");
                try (var files = Files.walk(source)) {
                    for (Path path : files.toList()) { Path target = pack.resolve(source.relativize(path)); if (Files.isDirectory(path)) Files.createDirectories(target); else Files.copy(path, target); }
                } catch (Exception e) { throw new RuntimeException(e); }
                var position = mc.player.blockPosition();
                write("local_position", "{\"title\":\"Local position\",\"goal\":{\"type\":\"position\",\"x\":" + position.getX() + ",\"y\":" + position.getY() + ",\"z\":" + position.getZ() + "}}");
                write("local_biome", "{\"title\":\"Local biome\",\"goal\":{\"type\":\"biome\",\"biome\":\"" + mc.level.getBiome(position).unwrapKey().orElseThrow().location() + "\"}}");
                write("local_dimension", "{\"title\":\"Local dimension\",\"goal\":{\"type\":\"dimension\"}}");
                write("custom_command", "{\"title\":\"Custom event\",\"goal\":{\"type\":\"custom\",\"detector\":\"quest_examples:dialogue\"}}");
                reload(); step++;
            }
            case 1 -> {
                check(StoryClient.definition(id("deliver_logs")) != null, "Reload synchronizes newly added datapack quests");
                mc.setScreen(new QuestScreen());
                for (String title : List.of(net.minecraft.network.chat.Component.translatable("quest.category.2").getString(), "交付木材"))
                    ((Button) mc.screen.children().stream().filter(widget -> widget instanceof Button button && button.getMessage().getString().equals(title)).findFirst().orElseThrow()).onPress();
                check(((QuestScreen) mc.screen).selected().id().equals(id("deliver_logs")), "Datapack quest appears as selectable UI row");
                pending = mc.getSingleplayerServer().submitAsync(this::tests); step++;
            }
            case 2 -> {
                check(StoryClient.state(id("deliver_logs")).stage() == AncientQuest.COMPLETE, "Server completion reaches client");
                try (var image = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(Path.of("../../output/quest-items.png")); }
                catch (Exception e) { throw new RuntimeException(e); }
                QuestClient.clearTracking(); QuestClient.track(QuestScreen.find(id("camp")));
                check(NavigationClient.active() != null && NavigationClient.active().x() == 100, "Datapack position drives navigation");
                write("deliver_logs", "{\"title\":\"Reloaded delivery\",\"goal\":{\"type\":\"item_submit\",\"item\":\"minecraft:diamond\",\"count\":4},\"rewards\":[{\"item\":\"minecraft:diamond\",\"count\":5}]}");
                write("camp", "{\"title\":\"Moved camp\",\"goal\":{\"type\":\"position\",\"x\":200,\"y\":64,\"z\":100}}");
                reload(); step++;
            }
            case 3 -> {
                check(StoryClient.text(StoryClient.definition(id("deliver_logs")).title()).getString().equals("Reloaded delivery"), "Reload updates quest text without restart");
                check(StoryClient.state(id("deliver_logs")).stage() == AncientQuest.COMPLETE, "Definition edit preserves completed record");
                check(StoryClient.state(id("camp")).stage() == AncientQuest.AVAILABLE && NavigationClient.active() == null, "Changed active goal resets stale navigation");
                pending = mc.getSingleplayerServer().submitAsync(() -> { request("deliver_logs"); check(player().getInventory().countItem(Items.DIAMOND) == 0, "Reload cannot grant completion rewards again"); });
                write("gather_logs", "{\"enabled\":false}");
                for (String name : List.of("camp", "deliver_logs")) write(name, "{\"enabled\":false}");
                step++;
            }
            case 4 -> { reload(); step++; }
            case 5 -> {
                check(StoryClient.definition(id("gather_logs")) == null, "Disabled definitions disappear from client");
                mc.setScreen(new QuestScreen());
                try (var image = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(Path.of("../../output/quest-datapack.png")); }
                catch (Exception e) { throw new RuntimeException(e); }
                pending = mc.getSingleplayerServer().submitAsync(() -> check(QuestService.data(player().serverLevel()).get(player().getUUID(), id("deliver_logs")).stage() == AncientQuest.COMPLETE, "Removed quest retains saved record"));
                step++;
            }
            case 6 -> {
                try { Files.writeString(Path.of("../../output/quest-client-validation.json"), "{\"status\":\"passed\",\"scope\":\"quest_ui_ancient_city_datapacks_detectors\",\"checks\":" + checks + "}"); }
                catch (Exception e) { throw new RuntimeException(e); }
                mc.setScreen(null); delay = 600; step++;
            }
            case 7 -> { step++; mc.stop(); }
        }
    }
}
