package dev.events;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/** Подарки Деда Мороза: светящийся значок редкости на земле, при подборе превращается в случайный предмет. */
public final class Gifts {
    private Gifts() {}

    private static final class Gift {
        final ItemEntity entity;
        final Loot.Rarity rarity;
        final PlayerTeam team;
        int age = 0;

        Gift(ItemEntity e, Loot.Rarity r, PlayerTeam t) {
            this.entity = e;
            this.rarity = r;
            this.team = t;
        }
    }

    private static final List<Gift> LIST = new ArrayList<>();
    private static final int LIFETIME = 3600; // 3 минуты

    public static void spawn(ServerLevel level, double x, double y, double z, Loot.Rarity rar) {
        RandomSource r = level.getRandom();
        ItemEntity e = new ItemEntity(level, x, y, z, new ItemStack(rar.icon));
        e.setPickUpDelay(32767); // ванильный подбор отключён, подбираем сами
        e.setCustomName(Component.literal(rar.title).withStyle(rar.color, ChatFormatting.BOLD));
        e.setCustomNameVisible(true);
        e.setGlowingTag(true);
        e.setDeltaMovement((r.nextDouble() - 0.5) * 0.5, 0.15, (r.nextDouble() - 0.5) * 0.5);

        Scoreboard sb = level.getServer().getScoreboard();
        PlayerTeam team = sb.getPlayerTeam(rar.team);
        if (team == null) {
            team = sb.addPlayerTeam(rar.team);
            team.setColor(rar.color);
        }
        sb.addPlayerToTeam(e.getScoreboardName(), team);

        level.addFreshEntity(e);
        LIST.add(new Gift(e, rar, team));
    }

    public static void tick(MinecraftServer server) {
        Iterator<Gift> it = LIST.iterator();
        while (it.hasNext()) {
            Gift g = it.next();
            g.age++;
            if (g.entity.isRemoved() || g.age > LIFETIME) {
                remove(server, g);
                it.remove();
                continue;
            }
            if (g.age < 10 || !(g.entity.level() instanceof ServerLevel level)) continue;
            Player p = level.getNearestPlayer(g.entity, 1.5);
            if (!(p instanceof ServerPlayer sp) || !sp.isAlive()) continue;

            ItemStack reward = Loot.reward(g.rarity, level.registryAccess(), level.getRandom());
            Component name = reward.getHoverName();
            int count = reward.getCount();
            if (!sp.getInventory().add(reward)) {
                sp.drop(reward, false);
            }
            sp.displayClientMessage(Component.literal(g.rarity.title + ": ")
                .withStyle(g.rarity.color).append(Component.literal("x" + count + " ").append(name)), true);

            var pos = g.entity.position();
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 1.2f);
            if (g.rarity == Loot.Rarity.LEGENDARY) {
                level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
                level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, pos.x, pos.y + 0.5, pos.z, 30, 0.4, 0.5, 0.4, 0.3);
            } else if (g.rarity == Loot.Rarity.EPIC) {
                level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.4f);
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.x, pos.y + 0.5, pos.z, 12, 0.3, 0.4, 0.3, 0.1);
            }
            remove(server, g);
            it.remove();
        }
    }

    private static void remove(MinecraftServer server, Gift g) {
        server.getScoreboard().removePlayerFromTeam(g.entity.getScoreboardName(), g.team);
        g.entity.discard();
    }

    public static void clear(MinecraftServer server) {
        for (Gift g : LIST) remove(server, g);
        LIST.clear();
    }
}
