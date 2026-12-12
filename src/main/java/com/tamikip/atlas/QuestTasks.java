package com.tamikip.atlas;

import com.tamikip.atlas.data.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

public final class QuestTasks {
    private static final java.util.Map<ResourceLocation, java.util.function.ToIntBiFunction<ServerPlayer, QuestDefinition>> CUSTOM = new java.util.concurrent.ConcurrentHashMap<>();
    public static void registerDetector(ResourceLocation id, java.util.function.ToIntBiFunction<ServerPlayer, QuestDefinition> detector) {
        if (CUSTOM.putIfAbsent(id, java.util.Objects.requireNonNull(detector)) != null) throw new IllegalArgumentException("Duplicate quest detector: " + id);
    }
    private static <T> boolean matches(Holder<T> holder, ResourceKey<? extends Registry<T>> registry, String target) {
        return target.startsWith("#") ? holder.is(TagKey.create(registry, ResourceLocation.parse(target.substring(1))))
            : holder.is(ResourceKey.create(registry, ResourceLocation.parse(target)));
    }
    private static int slot(int index) { return index == 36 ? 40 : index; }
    public static int items(ServerPlayer player, String target, int limit, boolean consume) {
        int total = 0;
        for (int i = 0; i < 37 && total < limit; i++) {
            var stack = player.getInventory().getItem(slot(i));
            if (!stack.isEmpty() && matches(stack.getItemHolder(), Registries.ITEM, target)) {
                int amount = Math.min(stack.getCount(), limit - total); total += amount; if (consume) stack.shrink(amount);
            }
        }
        return total;
    }
    public static int experience(ServerPlayer player) {
        long level = player.experienceLevel;
        long base = level <= 16 ? level * level + 6 * level : level <= 31 ? (5 * level * level - 81 * level + 720) / 2 : (9 * level * level - 325 * level + 4440) / 2;
        return (int) Math.min(Integer.MAX_VALUE, base + Math.round(player.experienceProgress * player.getXpNeededForNextLevel()));
    }
    public static void detect(ServerPlayer player, QuestDefinition q, AncientQuest state) {
        var goal = q.goal(); int progress = state.progress(); boolean done = false;
        switch (goal.type()) {
            case "structure" -> {
                if (player.serverLevel() == QuestService.level(player, q)) {
                    var structure = player.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ResourceLocation.parse(goal.structure()));
                    var start = player.serverLevel().structureManager().getStructureWithPieceAt(player.blockPosition(), structure);
                    done = state.reached(true, start.isValid(), start.isValid() ? start.getChunkPos().toLong() : 0);
                }
            }
            case "position" -> done = player.serverLevel() == QuestService.level(player, q) && player.position().distanceToSqr(new Vec3(goal.x() + .5, goal.y(), goal.z() + .5)) <= (double) goal.radius() * goal.radius();
            case "dimension" -> done = player.serverLevel() == QuestService.level(player, q);
            case "biome" -> done = matches(player.level().getBiome(player.blockPosition()), Registries.BIOME, goal.target());
            case "item_detect" -> progress = items(player, goal.target(), goal.count(), false);
            case "xp_detect" -> progress = Math.min(goal.count(), experience(player));
            case "advancement" -> {
                var advancement = player.server.getAdvancements().get(ResourceLocation.parse(goal.target()));
                done = advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
            }
            case "stat" -> progress = stat(player, goal);
            case "custom" -> {
                var detector = CUSTOM.get(ResourceLocation.parse(goal.target()));
                if (detector != null) progress = detector.applyAsInt(player, q);
            }
            case "observe_block" -> {
                var hit = player.pick(Math.min(goal.radius(), 32), 1, false);
                done = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK && matches(player.level().getBlockState(block.getBlockPos()).getBlockHolder(), Registries.BLOCK, goal.target());
            }
            case "observe_entity" -> {
                int range = Math.min(goal.radius(), 32); var eye = player.getEyePosition(); var direction = player.getViewVector(1).scale(range);
                var block = player.pick(range, 1, false);
                double limit = block.getType() == HitResult.Type.MISS ? range * range : eye.distanceToSqr(block.getLocation());
                var hit = ProjectileUtil.getEntityHitResult(player, eye, eye.add(direction), player.getBoundingBox().expandTowards(direction).inflate(1),
                    entity -> !entity.isSpectator() && entity.isPickable(), limit);
                done = hit != null && matches(hit.getEntity().getType().builtInRegistryHolder(), Registries.ENTITY_TYPE, goal.target());
            }
            default -> { return; }
        }
        QuestService.progress(player, q, state, done ? goal.count() : progress);
    }
    @SuppressWarnings({"rawtypes", "unchecked"}) private static int stat(ServerPlayer player, QuestDefinition.Goal goal) {
        var type = BuiltInRegistries.STAT_TYPE.get(ResourceLocation.parse(goal.statType()));
        if (type == null) return 0;
        var value = type.getRegistry().get(ResourceLocation.parse(goal.target()));
        return value == null ? 0 : player.getStats().getValue(((net.minecraft.stats.StatType) type).get(value));
    }
    public static void submit(ServerPlayer player, QuestDefinition q, AncientQuest state) {
        int remaining = q.goal().count() - state.progress(), amount = 0;
        switch (q.goal().type()) {
            case "item_submit" -> amount = items(player, q.goal().target(), remaining, true);
            case "xp_submit" -> { amount = Math.min(remaining, experience(player)); player.giveExperiencePoints(-amount); }
            case "checkmark" -> amount = remaining;
            case "fluid_submit", "energy_submit" -> {
                for (int i = 0; i < 37 && amount < remaining; i++) {
                    var stack = player.getInventory().getItem(slot(i)); if (stack.getCount() != 1) continue;
                    if (q.goal().type().equals("energy_submit")) {
                        var energy = stack.getCapability(Capabilities.EnergyStorage.ITEM);
                        if (energy != null) amount += Math.clamp(energy.extractEnergy(remaining - amount, false), 0, remaining - amount);
                    } else {
                        var fluid = stack.copy().getCapability(Capabilities.FluidHandler.ITEM); if (fluid == null) continue;
                        for (int tank = 0; tank < fluid.getTanks() && amount < remaining; tank++) {
                            var content = fluid.getFluidInTank(tank);
                            if (content.isEmpty() || !matches(content.getFluid().builtInRegistryHolder(), Registries.FLUID, q.goal().target())) continue;
                            var request = content.copy(); request.setAmount(Math.min(content.getAmount(), remaining - amount));
                            var drained = fluid.drain(request, FluidAction.EXECUTE);
                            if (!drained.isEmpty()) { amount += Math.min(drained.getAmount(), remaining - amount); player.getInventory().setItem(slot(i), fluid.getContainer()); }
                        }
                    }
                }
            }
            default -> { return; }
        }
        player.getInventory().setChanged(); player.containerMenu.broadcastChanges();
        QuestService.progress(player, q, state, state.progress() + amount);
    }
    private static <T> void event(ServerPlayer player, String type, Holder<T> holder, ResourceKey<? extends Registry<T>> registry) {
        for (var q : QuestDefinitions.all.values()) {
            if (!q.goal().type().equals(type) || !QuestService.unlocked(player, q)) continue;
            var state = QuestService.data(player.serverLevel()).get(player.getUUID(), q.id());
            if (state.stage() == AncientQuest.ACTIVE && matches(holder, registry, q.goal().target())) QuestService.progress(player, q, state, state.progress() + 1);
        }
    }
    public static void killed(LivingDeathEvent event) {
        if (event.getSource().getEntity() instanceof ServerPlayer player) event(player, "kill", event.getEntity().getType().builtInRegistryHolder(), Registries.ENTITY_TYPE);
    }
    public static void broken(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player) event(player, "block_break", event.getState().getBlockHolder(), Registries.BLOCK);
    }
    public static void interacted(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getHand() == InteractionHand.MAIN_HAND)
            event(player, "interact_block", event.getLevel().getBlockState(event.getPos()).getBlockHolder(), Registries.BLOCK);
    }
}
