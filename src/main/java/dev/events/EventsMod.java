package dev.events;

import java.util.ArrayList;
import java.util.List;

import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;

public class EventsMod implements ModInitializer {
    static final List<GameEvent> ACTIVE = new ArrayList<>();

    @Override
    public void onInitialize() {
        // /spawn magic_chest | /spawn snowfall | /spawn stop
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(Commands.literal("spawn")
                .then(Commands.literal("magic_chest").executes(c -> spawnChest(c.getSource())))
                .then(Commands.literal("magic_chess").executes(c -> spawnChest(c.getSource())))
                .then(Commands.literal("snowfall").executes(c -> spawnSnow(c.getSource())))
                .then(Commands.literal("stop").executes(c -> stopAll(c.getSource())))));

        ServerTickEvents.END_SERVER_TICK.register(server -> ACTIVE.removeIf(e -> !e.tick(server)));

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (GameEvent e : ACTIVE) e.stop();
            ACTIVE.clear();
        });

        // ПКМ по сундукам ивентов
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            for (GameEvent e : ACTIVE) {
                if (e.interact(world, hit.getBlockPos(), sp)) return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        // нельзя ломать сундуки и крепость во время ивента
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, be) -> {
            for (GameEvent e : ACTIVE) {
                if (e.protects(world, pos)) return false;
            }
            return true;
        });
    }

    private static int spawnChest(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        ACTIVE.add(new MagicChestEvent(p));
        return 1;
    }

    private static int spawnSnow(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        ACTIVE.add(new SnowfallEvent(p));
        return 1;
    }

    private static int stopAll(CommandSourceStack src) {
        for (GameEvent e : ACTIVE) e.stop();
        ACTIVE.clear();
        src.sendSuccess(() -> Component.literal("Все ивенты остановлены."), false);
        return 1;
    }

    /** Сообщение в чат игрокам рядом с точкой. */
    static void tell(ServerLevel level, double x, double y, double z, double radius, Component msg) {
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(x, y, z) <= radius * radius) p.displayClientMessage(msg, false);
        }
    }

    /** Подсказка над хотбаром игрокам рядом с точкой. */
    static void hint(ServerLevel level, double x, double y, double z, double radius, Component msg) {
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(x, y, z) <= radius * radius) p.displayClientMessage(msg, true);
        }
    }
}
