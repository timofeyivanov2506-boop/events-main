package dev.events;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

public interface GameEvent {
    /** @return false, когда ивент завершён */
    boolean tick(MinecraftServer server);

    void stop();

    /** Блок нельзя ломать, пока идёт ивент. */
    default boolean protects(Level level, BlockPos pos) { return false; }

    /** ПКМ по блоку. @return true, если клик обработан ивентом. */
    default boolean interact(Level level, BlockPos pos, ServerPlayer player) { return false; }
}
