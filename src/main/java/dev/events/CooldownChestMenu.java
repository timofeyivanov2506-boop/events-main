package dev.events;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;

/** Обычное меню сундука 9x3, но предметы можно брать не чаще раза в 0.5 сек (10 тиков). */
public class CooldownChestMenu extends ChestMenu {
    private static final int COOLDOWN_TICKS = 10;
    final Container chest;
    private long lastTake = -1000;

    public CooldownChestMenu(int id, Inventory inv, Container chest) {
        super(MenuType.GENERIC_9x3, id, inv, chest, 3);
        this.chest = chest;
    }

    @Override
    public void clicked(int slotId, int button, ClickType type, Player player) {
        // двойной клик собирал бы все предметы разом - запрещаем
        if (type == ClickType.PICKUP_ALL) {
            sendAllDataToRemote();
            return;
        }
        if (type != ClickType.QUICK_CRAFT && slotId >= 0 && slotId < 27 && slots.get(slotId).hasItem()) {
            long now = player.level().getGameTime();
            if (now - lastTake < COOLDOWN_TICKS) {
                sendAllDataToRemote();
                if (player instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.literal("Не так быстро!").withStyle(ChatFormatting.RED), true);
                }
                return;
            }
            lastTake = now;
        }
        super.clicked(slotId, button, type, player);
    }
}
