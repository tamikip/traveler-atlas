package com.tamikip.atlas;

import net.blay09.mods.waystones.api.*;
import net.blay09.mods.waystones.config.WaystonesConfig;
import net.blay09.mods.waystones.menu.WaystoneSelectionListBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public final class WaystonesCompat {
    private static final ResourceLocation STONE = ResourceLocation.fromNamespaceAndPath("waystones", "warp_stone");
    private static ItemStack stone(ServerPlayer player) {
        var item = BuiltInRegistries.ITEM.get(STONE);
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(item)) return stack;
        }
        return ItemStack.EMPTY;
    }
    private static List<MutablePersonalizedWaystone> targets(ServerPlayer player, ItemStack stone, boolean quick) {
        var builder = new WaystoneSelectionListBuilder(player).skipSortingIndexUpdate();
        if (quick) builder.withInventoryButtonTargets().withFlags(Set.of(TeleportFlags.INVENTORY_BUTTON));
        else if (!stone.isEmpty()) builder.withTargetsForItem(stone);
        else builder.withTargetsForPlayer();
        return builder.build().stream().filter(w -> w.isValid() && w.getWaystoneType().equals(WaystoneTypes.WAYSTONE)).toList();
    }
    public static AnchorPackets.Snapshot snapshot(ServerPlayer player) {
        boolean quick = AtlasConfig.QUICK_TELEPORT.get(); var stone = stone(player);
        var seen = new HashSet<UUID>();
        var entries = targets(player, stone, quick).stream().filter(w -> seen.add(w.getWaystoneUid())).limit(1024).map(w -> {
            var pos = w.getPos(); String name = w.getEffectiveName().getString();
            return new AnchorPackets.Anchor(w.getWaystoneUid(), name.substring(0, Math.min(128, name.length())),
                w.getDimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
        }).toList();
        return new AnchorPackets.Snapshot(true, quick, !stone.isEmpty(), entries);
    }
    private static boolean permitted(ServerPlayer player, ItemStack source, boolean quick, UUID id) {
        if (!player.isAlive() || player.hasDisconnected()) return false;
        if (quick) { if (!AtlasConfig.QUICK_TELEPORT.get()) return false; }
        else {
            boolean present = false;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) if (player.getInventory().getItem(i) == source) present = true;
            if (!present || source.isEmpty() || player.getCooldowns().isOnCooldown(source.getItem())) return false;
        }
        return targets(player, source, quick).stream().anyMatch(w -> w.getWaystoneUid().equals(id));
    }
    private static CompletableFuture<AnchorPackets.Result> denied(String key) {
        return CompletableFuture.completedFuture(new AnchorPackets.Result(false, Component.translatable(key)));
    }
    public static CompletableFuture<AnchorPackets.Result> teleport(ServerPlayer player, UUID id) {
        boolean quick = AtlasConfig.QUICK_TELEPORT.get(); ItemStack source = quick ? ItemStack.EMPTY : stone(player);
        if (!quick && source.isEmpty()) return denied("atlas.anchor.requires_stone");
        if (!quick && player.getCooldowns().isOnCooldown(source.getItem())) return denied("atlas.anchor.cooldown");
        var target = targets(player, source, quick).stream().filter(w -> w.getWaystoneUid().equals(id)).findFirst().orElse(null);
        if (target == null) return denied("atlas.anchor.unavailable");
        // Revalidate inventory and visibility after Waystones finishes loading destination chunks.
        var guarded = new WaystoneDelegate(target) {
            @Override public boolean isValid() { return permitted(player, source, quick, id) && super.isValid(); }
            @Override public boolean isValidInLevel(ServerLevel level) { return permitted(player, source, quick, id) && super.isValidInLevel(level); }
        };
        var created = WaystonesAPI.createUncheckedDefaultTeleportContext(player, guarded, context -> {
            if (quick) context.addFlag(TeleportFlags.INVENTORY_BUTTON); else context.setWarpItem(source);
        });
        if (created.right().isPresent()) return CompletableFuture.completedFuture(new AnchorPackets.Result(false, created.right().get().getComponent()));
        return WaystonesAPI.tryTeleportAsync(created.left().orElseThrow()).thenApply(answer -> {
            if (answer.right().isPresent()) return new AnchorPackets.Result(false, answer.right().get().getComponent());
            if (!quick && WaystonesConfig.getActive().teleports.enableDurability)
                source.hurtAndBreak(1, player.serverLevel(), player, item -> {});
            return new AnchorPackets.Result(true, Component.translatable("atlas.anchor.arrived"));
        });
    }
}
