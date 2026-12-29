package com.ascensionlib.arena;

import com.ascensionlib.signature.AceMoves;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;

/** {@code /arena}: there and back; {@code join} takes the seat in a lobby one was invited to; {@code watch} is what the buttons of the stands do. For staff: {@code rebuild} mends the island, {@code season next confirm} ends the season of the ranks. */
public final class ArenaCommands {
    private ArenaCommands() {}

    /** Everything of The Arena. Call once. */
    public static void register() {
        ArenaWorld.register();
        ArenaFight.register();
        Duel.register();
        Duels.register();
        BattleStages.register();
        Watch.register();
        ArenaLogs.register();
        ArenaWeb.register();
        for (var gym : Gym.ALL) AceMoves.house(gym.move().name(), gym.move().spec(), gym.script());
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("arena")
                .executes(ctx -> {
                    ArenaWorld.enter(ctx.getSource().getPlayerOrException());
                    return 1;
                })
                .then(Commands.literal("leave").executes(ctx -> {
                    ArenaWorld.leave(ctx.getSource().getPlayerOrException());
                    return 1;
                }))
                // the [Join] of an invitation
                .then(Commands.literal("join").then(Commands.argument("player", StringArgumentType.word()).executes(ctx -> {
                    Lobby.join(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "player"));
                    return 1;
                })))
                .then(Commands.literal("watch").executes(ctx -> {
                            var player = ctx.getSource().getPlayerOrException();
                            if (ArenaWorld.here(player.level()) && !Duel.busy(player.getUUID())) Duels.open(player, "watch");
                            else player.sendSystemMessage(Component.literal("You can watch from inside The Arena. Type /arena to go there."));
                            return 1;
                        })
                        .then(Commands.literal("leave").executes(ctx -> {
                            Watch.leave(ctx.getSource().getPlayerOrException());
                            return 1;
                        }))
                        .then(Commands.literal("cheer").then(Commands.argument("side", IntegerArgumentType.integer(1, 2)).executes(ctx -> {
                            Watch.cheer(ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "side") - 1);
                            return 1;
                        }))))
                // a rude name goes back to the usual one
                .then(Commands.literal("unname").requires(source -> source.hasPermission(2)).then(Commands.argument("player", GameProfileArgument.gameProfile()).executes(ctx -> {
                    for (var profile : GameProfileArgument.getGameProfiles(ctx, "player")) {
                        com.ascensionlib.AscensionApi.store().ifPresent(store -> store.arenaGymName(profile.getId(), "", System.currentTimeMillis()));
                        ctx.getSource().sendSuccess(() -> Component.literal(profile.getName() + "'s gym has its usual name again."), true);
                    }
                    return 1;
                })))
                .then(Commands.literal("season").requires(source -> source.hasPermission(3)).then(Commands.literal("next").executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal("This ends season " + Ranks.season() + " for everybody: they start one rank lower. It cannot be undone. Type /arena season next confirm to do it."), false);
                    return 1;
                }).then(Commands.literal("confirm").executes(ctx -> {
                    int season = Ranks.nextSeason();
                    ctx.getSource().sendSuccess(() -> Component.literal("Season " + season + " of The Arena has begun."), true);
                    return 1;
                }))))
                .then(Commands.literal("rebuild").requires(source -> source.hasPermission(2)).executes(ctx -> {
                    ArenaWorld.raise();
                    ctx.getSource().sendSuccess(() -> Component.literal("The island is being mended."), true);
                    return 1;
                }))));
    }
}
