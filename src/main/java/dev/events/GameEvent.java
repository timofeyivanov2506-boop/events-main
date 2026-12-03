package dev.events;

import net.minecraft.server.MinecraftServer;

public interface GameEvent {
    /** @return false, когда ивент завершён */
    boolean tick(MinecraftServer server);

    void stop();
}
