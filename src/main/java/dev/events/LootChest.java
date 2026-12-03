package dev.events;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/** Настоящее содержимое сундука (игрок видит только скрытые значки). 54 слота = двойной сундук. */
public final class LootChest {
    public final ItemStack[] items = new ItemStack[HiddenChestMenu.SIZE];

    public LootChest() {
        Arrays.fill(items, ItemStack.EMPTY);
    }

    /** weights: шансы редкости по порядку COMMON, RARE, EPIC, LEGENDARY. */
    public static LootChest generate(ServerLevel level, int count, int... weights) {
        LootChest c = new LootChest();
        RandomSource r = level.getRandom();
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < HiddenChestMenu.SIZE; i++) slots.add(i);
        Collections.shuffle(slots, new java.util.Random(r.nextLong()));
        for (int i = 0; i < Math.min(count, slots.size()); i++) {
            Loot.Rarity rar = Loot.Rarity.roll(r, weights);
            c.items[slots.get(i)] = Loot.reward(rar, level.registryAccess(), r);
        }
        return c;
    }
}
