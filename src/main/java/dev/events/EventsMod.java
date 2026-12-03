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
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;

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

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ACTIVE.removeIf(e -> !e.tick(server));
            Gifts.tick(server);
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (GameEvent e : ACTIVE) e.stop();
            ACTIVE.clear();
            Gifts.clear(server);
        });

        // ПКМ по магическому сундуку открывает наше меню с задержкой
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            MagicChestEvent ev = chestAt(world, hit.getBlockPos());
            if (ev == null) return InteractionResult.PASS;
            if (!world.isClientSide() && player instanceof ServerPlayer sp) ev.open(sp);
            return InteractionResult.SUCCESS;
        });

        // нельзя сломать магический сундук
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, be) -> chestAt(world, pos) == null);
    }

    private static MagicChestEvent chestAt(Level world, BlockPos pos) {
        for (GameEvent e : ACTIVE) {
            if (e instanceof MagicChestEvent m && m.level == world && m.pos.equals(pos)) return m;
        }
        return null;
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
        Gifts.clear(src.getServer());
        src.sendSuccess(() -> Component.literal("Все ивенты остановлены."), false);
        return 1;
    }

    /** Сообщение игрокам рядом с точкой. */
    static void tell(ServerLevel level, double x, double y, double z, double radius, Component msg) {
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(x, y, z) <= radius * radius) p.displayClientMessage(msg, false);
        }
    }
}
