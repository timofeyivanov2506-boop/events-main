package dev.events;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;

public class MagicChestEvent implements GameEvent {
    static final int DURATION = 3600; // 3 минуты

    final ServerLevel level;
    final BlockPos pos;
    final SimpleContainer container = new SimpleContainer(27);
    private final ServerBossEvent bar = new ServerBossEvent(
        Component.literal("Магический сундук"), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
    private int age = 0;

    public MagicChestEvent(ServerPlayer player) {
        this.level = (ServerLevel) player.level();
        this.pos = findSpot(player, level);

        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState()
            .setValue(ChestBlock.FACING, player.getDirection().getOpposite()));
        level.blockEvent(pos, Blocks.CHEST, 1, 1); // открытая крышка

        fill();
        updateBarPlayers();

        Vec3 c = pos.getCenter();
        level.playSound(null, c.x, c.y, c.z, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 1f, 0.8f);
        level.sendParticles(ParticleTypes.POOF, c.x, c.y + 0.5, c.z, 30, 0.5, 0.5, 0.5, 0.05);
        EventsMod.tell(level, c.x, c.y, c.z, 100,
            Component.literal("✦ Появился Магический сундук! У вас 3 минуты.").withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    private static BlockPos findSpot(ServerPlayer p, ServerLevel level) {
        Vec3 look = p.getLookAngle();
        double hx = look.x, hz = look.z;
        double len = Math.sqrt(hx * hx + hz * hz);
        if (len < 1e-4) { hx = 1; hz = 0; len = 1; }
        BlockPos c = BlockPos.containing(p.getX() + hx / len * 2, p.getY(), p.getZ() + hz / len * 2);
        for (int dy : new int[] {0, 1, -1, 2, -2}) {
            BlockPos t = c.offset(0, dy, 0);
            if (level.getBlockState(t).isAir() && level.getBlockState(t.below()).blocksMotion()) return t;
        }
        return p.blockPosition();
    }

    private void fill() {
        RandomSource r = level.getRandom();
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < 27; i++) slots.add(i);
        Collections.shuffle(slots, new java.util.Random(r.nextLong()));
        int n = 14 + r.nextInt(7);
        for (int i = 0; i < n; i++) {
            Loot.Rarity rar = Loot.Rarity.roll(r, 15, 30, 35, 20);
            container.setItem(slots.get(i), Loot.reward(rar, level.registryAccess(), r));
        }
    }

    public void open(ServerPlayer p) {
        p.openMenu(new SimpleMenuProvider(
            (id, inv, pl) -> new CooldownChestMenu(id, inv, container),
            Component.literal("Магический сундук")));
    }

    private void updateBarPlayers() {
        Vec3 c = pos.getCenter();
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(c) < 80 * 80) bar.addPlayer(p);
            else bar.removePlayer(p);
        }
    }

    @Override
    public boolean tick(MinecraftServer server) {
        age++;
        Vec3 c = pos.getCenter();
        if (age % 4 == 0) {
            level.sendParticles(ParticleTypes.ENCHANT, c.x, c.y + 1.0, c.z, 12, 0.6, 0.6, 0.6, 0.6);
            level.sendParticles(ParticleTypes.END_ROD, c.x, c.y + 0.8, c.z, 1, 0.3, 0.3, 0.3, 0.02);
        }
        if (age % 20 == 0) {
            updateBarPlayers();
            int s = (DURATION - age) / 20;
            bar.setName(Component.literal(String.format("Магический сундук — %d:%02d", s / 60, s % 60)));
            if (!level.getBlockState(pos).is(Blocks.CHEST)) { stop(); return false; }
        }
        if (age % 5 == 0) bar.setProgress(Math.max(0f, 1f - age / (float) DURATION));
        if (age >= DURATION) { stop(); return false; }
        return true;
    }

    @Override
    public void stop() {
        for (ServerPlayer p : level.players()) {
            if (p.containerMenu instanceof CooldownChestMenu m && m.chest == container) p.closeContainer();
        }
        bar.removeAllPlayers();
        container.clearContent();
        Vec3 c = pos.getCenter();
        level.removeBlock(pos, false);
        level.sendParticles(ParticleTypes.POOF, c.x, c.y + 0.3, c.z, 40, 0.5, 0.5, 0.5, 0.08);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 1f, 0.7f);
    }
}
