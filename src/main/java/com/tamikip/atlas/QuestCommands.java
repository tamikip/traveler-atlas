package com.tamikip.atlas;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.*;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class QuestCommands {
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("travelerquest").requires(source -> source.hasPermission(2))
            .then(Commands.literal("progress").then(Commands.argument("players", EntityArgument.players())
                .then(Commands.argument("quest", ResourceLocationArgument.id())
                    .suggests((context, builder) -> SharedSuggestionProvider.suggest(QuestDefinitions.all.keySet(), builder))
                    .then(Commands.argument("amount", IntegerArgumentType.integer(0, 1000000)).executes(context -> {
                        var quest = QuestDefinitions.all.get(ResourceLocationArgument.getId(context, "quest").toString());
                        if (quest == null || !quest.goal().type().equals("custom")) return 0;
                        int updated = 0;
                        for (var player : EntityArgument.getPlayers(context, "players")) {
                            var state = QuestService.data(player.serverLevel()).get(player.getUUID(), quest.id());
                            if (state.stage() == com.tamikip.atlas.data.AncientQuest.ACTIVE && QuestService.unlocked(player, quest)) {
                                QuestService.progress(player, quest, state, IntegerArgumentType.getInteger(context, "amount")); updated++;
                            }
                        }
                        return updated;
                    }))))));
    }
}
