import java.nio.file.*;
import net.minecraft.nbt.*;

public final class PrepareWorld {
    public static void main(String[] args) throws Exception {
        var root = NbtIo.readCompressed(Path.of(args[0]), NbtAccounter.unlimitedHeap());
        var data = root.getCompound("Data");
        data.putString("LevelName", "Traveler Atlas Verification"); data.putBoolean("allowCommands", true); data.putInt("GameType", 1);
        data.putBoolean("confirmedExperimentalSettings", true);
        data.putInt("SpawnX", 0); data.putInt("SpawnY", 100); data.putInt("SpawnZ", 0);
        data.putLong("Time", 6000); data.putLong("DayTime", 6000); data.putBoolean("raining", false); data.putBoolean("thundering", false);
        data.getCompound("GameRules").putString("doDaylightCycle", "false");
        data.getCompound("GameRules").putString("doWeatherCycle", "false");
        var worldgen = data.getCompound("WorldGenSettings"); worldgen.putLong("seed", 8675309L);
        worldgen.putBoolean("generate_features", true); worldgen.putBoolean("bonus_chest", false);
        var dimensions = new CompoundTag();
        for (String name : new String[]{"overworld", "the_nether", "the_end"}) {
            var dimension = new CompoundTag(); dimension.putString("type", "minecraft:" + name);
            var generator = new CompoundTag(); generator.putString("type", "minecraft:noise");
            generator.putString("settings", "minecraft:" + (name.equals("the_nether") ? "nether" : name.equals("the_end") ? "end" : "overworld"));
            var biome = new CompoundTag();
            biome.putString("type", name.equals("the_end") ? "minecraft:the_end" : "minecraft:multi_noise");
            if (!name.equals("the_end")) biome.putString("preset", "minecraft:" + (name.equals("the_nether") ? "nether" : "overworld"));
            generator.put("biome_source", biome); dimension.put("generator", generator); dimensions.put("minecraft:" + name, dimension);
        }
        worldgen.put("dimensions", dimensions); data.put("WorldGenSettings", worldgen);
        var packs = new CompoundTag(); var enabled = new ListTag(); enabled.add(StringTag.valueOf("vanilla"));
        packs.put("Enabled", enabled); packs.put("Disabled", new ListTag()); data.put("DataPacks", packs);
        var player = new CompoundTag(); player.putString("Dimension", "minecraft:overworld");
        var pos = new ListTag(); for (double d : new double[]{.5, 110, .5}) pos.add(DoubleTag.valueOf(d)); player.put("Pos", pos);
        var motion = new ListTag(); for (int i = 0; i < 3; i++) motion.add(DoubleTag.valueOf(0)); player.put("Motion", motion);
        var rotation = new ListTag(); rotation.add(FloatTag.valueOf(0)); rotation.add(FloatTag.valueOf(30)); player.put("Rotation", rotation);
        player.putFloat("Health", 20); player.putInt("foodLevel", 20); player.putInt("playerGameType", 1);
        var abilities = new CompoundTag();
        for (String key : new String[]{"invulnerable", "mayfly", "instabuild", "mayBuild", "flying"}) abilities.putBoolean(key, true);
        abilities.putFloat("flySpeed", .05f); abilities.putFloat("walkSpeed", .1f); player.put("abilities", abilities);
        player.put("Inventory", new ListTag()); data.put("Player", player);
        Files.createDirectories(Path.of(args[1]).getParent()); NbtIo.writeCompressed(root, Path.of(args[1]));
    }
}
