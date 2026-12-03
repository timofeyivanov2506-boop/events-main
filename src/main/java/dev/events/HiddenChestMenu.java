package dev.events;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/**
 * Двойной сундук 9x6. Игрок видит только значки "???". Клик по значку = получить случайный
 * предмет прямо в инвентарь. После каждого взятия значки на 0.5 сек становятся красными (КД).
 */
public class HiddenChestMenu extends ChestMenu {
    public static final int SIZE = 54;
    static final int COOLDOWN_TICKS = 10;

    final LootChest loot;
    private final SimpleContainer display;
    private final Player owner;
    private long lastTake = -1000;

    private HiddenChestMenu(int id, Inventory inv, SimpleContainer display, LootChest loot) {
        super(MenuType.GENERIC_9x6, id, inv, display, 6);
        this.display = display;
        this.loot = loot;
        this.owner = inv.player;
        refresh();
    }

    public static HiddenChestMenu create(int id, Inventory inv, LootChest loot) {
        return new HiddenChestMenu(id, inv, new SimpleContainer(SIZE), loot);
    }

    private static ItemStack hiddenIcon() {
        ItemStack s = new ItemStack(Items.ENDER_EYE);
        s.set(DataComponents.CUSTOM_NAME, Component.literal("❖ ???")
            .withStyle(st -> st.withItalic(false)).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD));
        s.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("Нажми, чтобы достать").withStyle(st -> st.withItalic(false)).withStyle(ChatFormatting.GRAY))));
        return s;
    }

    private static ItemStack cooldownIcon() {
        ItemStack s = new ItemStack(Items.RED_STAINED_GLASS_PANE);
        s.set(DataComponents.CUSTOM_NAME, Component.literal("Подожди...")
            .withStyle(st -> st.withItalic(false)).withStyle(ChatFormatting.RED));
        return s;
    }

    /** Синхронизирует то, что видит игрок, с настоящим содержимым и КД. */
    public void refresh() {
        boolean cooling = owner.level().getGameTime() - lastTake < COOLDOWN_TICKS;
        for (int i = 0; i < SIZE; i++) {
            ItemStack want = loot.items[i].isEmpty() ? ItemStack.EMPTY : (cooling ? cooldownIcon() : hiddenIcon());
            if (!ItemStack.matches(display.getItem(i), want)) display.setItem(i, want);
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType type, Player player) {
        if (slotId >= 0 && slotId < SIZE) {
            if (type == ClickType.PICKUP || type == ClickType.QUICK_MOVE) take(slotId, player);
            sendAllDataToRemote();
            return;
        }
        if (type == ClickType.PICKUP_ALL) {
            sendAllDataToRemote();
            return;
        }
        super.clicked(slotId, button, type, player);
    }

    private void take(int slot, Player player) {
        ItemStack real = loot.items[slot];
        if (real.isEmpty()) return;
        long now = player.level().getGameTime();
        if (now - lastTake < COOLDOWN_TICKS) return;
        lastTake = now;
        loot.items[slot] = ItemStack.EMPTY;

        ItemStack give = real.copy();
        Component name = give.getHoverName();
        int count = give.getCount();
        if (!player.getInventory().add(give)) player.drop(give, false);

        if (player instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.literal("Получено: x" + count + " ").withStyle(ChatFormatting.GREEN).append(name), true);
            sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 1.1f);
        }
        refresh();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY; // нельзя перекладывать предметы в сундук
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return slot.index >= SIZE && super.canDragTo(slot);
    }

    public static void tickViewers(ServerLevel level, LootChest loot) {
        for (ServerPlayer p : level.players()) {
            if (p.containerMenu instanceof HiddenChestMenu m && m.loot == loot) m.refresh();
        }
    }

    public static void closeViewers(ServerLevel level, LootChest loot) {
        for (ServerPlayer p : level.players()) {
            if (p.containerMenu instanceof HiddenChestMenu m && m.loot == loot) p.closeContainer();
        }
    }
}
