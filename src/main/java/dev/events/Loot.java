package dev.events;

import net.minecraft.ChatFormatting;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

public final class Loot {
    private Loot() {}

    public enum Rarity {
        COMMON("Обычный", ChatFormatting.WHITE, Items.COPPER_INGOT, "gift_c"),
        RARE("Редкий", ChatFormatting.AQUA, Items.LAPIS_LAZULI, "gift_r"),
        EPIC("Эпический", ChatFormatting.LIGHT_PURPLE, Items.AMETHYST_SHARD, "gift_e"),
        LEGENDARY("Легендарный", ChatFormatting.GOLD, Items.GOLD_INGOT, "gift_l");

        public final String title;
        public final ChatFormatting color;
        public final Item icon;
        public final String team;

        Rarity(String title, ChatFormatting color, Item icon, String team) {
            this.title = title;
            this.color = color;
            this.icon = icon;
            this.team = team;
        }

        /** Взвешенный выбор редкости: веса по порядку COMMON, RARE, EPIC, LEGENDARY. */
        public static Rarity roll(RandomSource r, int... w) {
            int sum = 0;
            for (int x : w) sum += x;
            int v = r.nextInt(sum);
            for (int i = 0; i < w.length; i++) {
                if (v < w[i]) return values()[i];
                v -= w[i];
            }
            return COMMON;
        }
    }

    private record Ench(ResourceKey<Enchantment> key, int max) {}

    private static final Ench[] BOOKS = {
        new Ench(Enchantments.SHARPNESS, 5), new Ench(Enchantments.PROTECTION, 4),
        new Ench(Enchantments.UNBREAKING, 3), new Ench(Enchantments.EFFICIENCY, 5),
        new Ench(Enchantments.FORTUNE, 3), new Ench(Enchantments.MENDING, 1),
        new Ench(Enchantments.LOOTING, 3), new Ench(Enchantments.POWER, 5),
        new Ench(Enchantments.FEATHER_FALLING, 4), new Ench(Enchantments.FIRE_ASPECT, 2),
        new Ench(Enchantments.SWEEPING_EDGE, 3), new Ench(Enchantments.THORNS, 3),
        new Ench(Enchantments.DEPTH_STRIDER, 3),
    };

    private static final Item[][] ARMOR = {
        {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS},
        {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS},
        {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS},
    };
    private static final Item[] SWORDS = {Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD};

    public static ItemStack dyed(Item item, int rgb) {
        ItemStack s = new ItemStack(item);
        s.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb));
        return s;
    }

    private static ItemStack ench(RegistryAccess ra, ItemStack s, ResourceKey<Enchantment> k, int lvl) {
        var reg = ra.lookupOrThrow(Registries.ENCHANTMENT);
        s.enchant(reg.getOrThrow(k), lvl);
        return s;
    }

    private static ItemStack armor(RegistryAccess ra, RandomSource r, int tier, int prot, boolean mending) {
        ItemStack s = new ItemStack(ARMOR[tier][r.nextInt(4)]);
        ench(ra, s, Enchantments.PROTECTION, prot);
        ench(ra, s, Enchantments.UNBREAKING, 3);
        if (mending) ench(ra, s, Enchantments.MENDING, 1);
        return s;
    }

    private static ItemStack sword(RegistryAccess ra, int tier, int sharp, boolean full) {
        ItemStack s = new ItemStack(SWORDS[tier]);
        ench(ra, s, Enchantments.SHARPNESS, sharp);
        ench(ra, s, Enchantments.UNBREAKING, 3);
        if (full) {
            ench(ra, s, Enchantments.FIRE_ASPECT, 2);
            ench(ra, s, Enchantments.LOOTING, 3);
            ench(ra, s, Enchantments.MENDING, 1);
        }
        return s;
    }

    private static ItemStack book(RegistryAccess ra, RandomSource r, int drop) {
        Ench e = BOOKS[r.nextInt(BOOKS.length)];
        ItemStack s = new ItemStack(Items.ENCHANTED_BOOK);
        ench(ra, s, e.key(), Math.max(1, e.max() - r.nextInt(drop + 1)));
        return s;
    }

    private static ItemStack tool(RegistryAccess ra, Item item, boolean mending) {
        ItemStack s = new ItemStack(item);
        ench(ra, s, Enchantments.EFFICIENCY, 5);
        ench(ra, s, Enchantments.FORTUNE, 3);
        ench(ra, s, Enchantments.UNBREAKING, 3);
        if (mending) ench(ra, s, Enchantments.MENDING, 1);
        return s;
    }

    private static ItemStack n(Item item, RandomSource r, int min, int span) {
        return new ItemStack(item, min + r.nextInt(span));
    }

    /** Случайная награда нужной редкости. */
    public static ItemStack reward(Rarity rar, RegistryAccess ra, RandomSource r) {
        switch (rar) {
            case COMMON:
                return switch (r.nextInt(9)) {
                    case 0 -> n(Items.COOKED_BEEF, r, 8, 9);
                    case 1 -> n(Items.BREAD, r, 8, 9);
                    case 2 -> n(Items.COAL, r, 10, 15);
                    case 3 -> n(Items.IRON_INGOT, r, 4, 8);
                    case 4 -> n(Items.ARROW, r, 16, 33);
                    case 5 -> n(Items.COOKIE, r, 12, 20);
                    case 6 -> n(Items.GOLD_INGOT, r, 3, 5);
                    case 7 -> n(Items.BAKED_POTATO, r, 8, 9);
                    default -> n(Items.TORCH, r, 16, 17);
                };
            case RARE:
                return switch (r.nextInt(10)) {
                    case 0 -> n(Items.GOLDEN_APPLE, r, 1, 3);
                    case 1 -> n(Items.ENDER_PEARL, r, 2, 4);
                    case 2 -> n(Items.EXPERIENCE_BOTTLE, r, 8, 13);
                    case 3 -> PotionContents.createItemStack(Items.POTION, Potions.STRONG_HEALING);
                    case 4 -> armor(ra, r, 0, 3, false);
                    case 5 -> sword(ra, 0, 3, false);
                    case 6 -> n(Items.DIAMOND, r, 2, 3);
                    case 7 -> n(Items.GOLDEN_CARROT, r, 12, 13);
                    case 8 -> PotionContents.createItemStack(Items.POTION, Potions.LONG_FIRE_RESISTANCE);
                    default -> book(ra, r, 3);
                };
            case EPIC:
                return switch (r.nextInt(9)) {
                    case 0 -> armor(ra, r, 1, 3 + r.nextInt(2), r.nextBoolean());
                    case 1 -> sword(ra, 1, 4 + r.nextInt(2), false);
                    case 2 -> book(ra, r, 1);
                    case 3 -> new ItemStack(Items.TOTEM_OF_UNDYING);
                    case 4 -> n(Items.NETHERITE_SCRAP, r, 2, 3);
                    case 5 -> PotionContents.createItemStack(Items.POTION, Potions.STRONG_STRENGTH);
                    case 6 -> n(Items.DIAMOND, r, 6, 7);
                    case 7 -> tool(ra, Items.DIAMOND_PICKAXE, false);
                    default -> {
                        ItemStack bow = new ItemStack(Items.BOW);
                        ench(ra, bow, Enchantments.POWER, 5);
                        ench(ra, bow, Enchantments.FLAME, 1);
                        ench(ra, bow, Enchantments.UNBREAKING, 3);
                        yield bow;
                    }
                };
            default:
                return switch (r.nextInt(8)) {
                    case 0 -> sword(ra, 2, 5, true);
                    case 1 -> armor(ra, r, 2, 4, true);
                    case 2 -> {
                        ItemStack e = new ItemStack(Items.ELYTRA);
                        ench(ra, e, Enchantments.UNBREAKING, 3);
                        ench(ra, e, Enchantments.MENDING, 1);
                        yield e;
                    }
                    case 3 -> n(Items.ENCHANTED_GOLDEN_APPLE, r, 2, 3);
                    case 4 -> n(Items.NETHERITE_INGOT, r, 2, 3);
                    case 5 -> {
                        ItemStack t = new ItemStack(Items.TRIDENT);
                        ench(ra, t, Enchantments.LOYALTY, 3);
                        ench(ra, t, Enchantments.IMPALING, 5);
                        ench(ra, t, Enchantments.UNBREAKING, 3);
                        ench(ra, t, Enchantments.MENDING, 1);
                        yield t;
                    }
                    case 6 -> {
                        ItemStack m = new ItemStack(Items.MACE);
                        ench(ra, m, Enchantments.DENSITY, 5);
                        ench(ra, m, Enchantments.UNBREAKING, 3);
                        ench(ra, m, Enchantments.MENDING, 1);
                        yield m;
                    }
                    default -> tool(ra, Items.NETHERITE_PICKAXE, true);
                };
        }
    }
}
