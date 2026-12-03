package dev.events;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

public class SnowfallEvent implements GameEvent {
    // ---- настройки (в тиках, 20 тиков = 1 секунда) ----
    static final int SNOW_TICKS = 3600;   // снегопад до прилёта Деда Мороза: 3 минуты
    static final int ARRIVE_TICKS = 100;  // пролёт Деда Мороза к месту
    static final int GIVE_TICKS = 1200;   // раздача подарков: 60 сек
    static final int DEPART_TICKS = 100;  // отлёт
    static final int GIFT_EVERY = 12;     // подарок каждые 0.6 сек

    enum Phase { SNOW, ARRIVE, GIVE, FLAKE, DEPART }

    private final ServerLevel level;
    private final double cx, cy, cz;
    private final ServerBossEvent bar = new ServerBossEvent(
        Component.literal("Снегопад"), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);

    private Phase phase = Phase.SNOW;
    private int pt = 0;
    private int orbitT = 0;
    private Mob santa;
    private Entity sleigh;
    private Vec3 pos = Vec3.ZERO;
    private Vec3 departFrom = Vec3.ZERO;
    private double flakeY;

    public SnowfallEvent(ServerPlayer player) {
        this.level = (ServerLevel) player.level();
        this.cx = player.getX();
        this.cy = player.getY();
        this.cz = player.getZ();
        updateBarPlayers();
        EventsMod.tell(level, cx, cy, cz, 100,
            Component.literal("❄ Начался снегопад! Через 3 минуты прилетит Дед Мороз.").withStyle(ChatFormatting.AQUA));
    }

    private void next(Phase p) { phase = p; pt = 0; }

    private Vec3 orbit(int t) {
        double a = t * 0.04;
        return new Vec3(cx + 9 * Math.cos(a), cy + 14, cz + 9 * Math.sin(a));
    }

    private void updateBarPlayers() {
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(cx, cy, cz) < 100 * 100) bar.addPlayer(p);
            else bar.removePlayer(p);
        }
    }

    private static String fmt(int ticks) {
        int s = Math.max(0, ticks) / 20;
        return String.format("%d:%02d", s / 60, s % 60);
    }

    @Override
    public boolean tick(MinecraftServer server) {
        pt++;
        snow();
        if (pt % 20 == 0) updateBarPlayers();
        boolean barTick = pt % 5 == 0;

        switch (phase) {
            case SNOW -> {
                if (barTick) {
                    bar.setName(Component.literal("Снегопад — Дед Мороз прилетит через " + fmt(SNOW_TICKS - pt)));
                    bar.setProgress(Math.max(0f, 1f - pt / (float) SNOW_TICKS));
                }
                if (pt >= SNOW_TICKS) {
                    spawnSanta();
                    bar.setColor(BossEvent.BossBarColor.RED);
                    bar.setName(Component.literal("Дед Мороз раздаёт подарки!"));
                    EventsMod.tell(level, cx, cy, cz, 100,
                        Component.literal("🎅 Дед Мороз прилетел! Подбирайте подарки!").withStyle(ChatFormatting.RED));
                    next(Phase.ARRIVE);
                }
            }
            case ARRIVE -> {
                orbitT++;
                double p = Math.min(1.0, pt / (double) ARRIVE_TICKS);
                double e = p * p * (3 - 2 * p);
                Vec3 start = new Vec3(cx + 80, cy + 40, cz);
                move(start.lerp(orbit(orbitT), e));
                if (pt >= ARRIVE_TICKS) next(Phase.GIVE);
            }
            case GIVE -> {
                orbitT++;
                move(orbit(orbitT));
                if (pt % GIFT_EVERY == 0) dropGift();
                if (pt % 40 == 0) {
                    level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 1.5f,
                        0.9f + level.getRandom().nextFloat() * 0.4f);
                }
                if (barTick) bar.setProgress(Math.max(0f, 1f - pt / (float) GIVE_TICKS));
                if (pt >= GIVE_TICKS) {
                    flakeY = cy + 45;
                    bar.setColor(BossEvent.BossBarColor.PINK);
                    bar.setName(Component.literal("Берегись! Падает гигантская снежинка!"));
                    bar.setProgress(1f);
                    EventsMod.tell(level, cx, cy, cz, 100,
                        Component.literal("❄ С неба падает огромная снежинка! Отойдите!").withStyle(ChatFormatting.AQUA));
                    next(Phase.FLAKE);
                }
            }
            case FLAKE -> {
                orbitT++;
                move(orbit(orbitT));
                flakeY -= 1.0;
                if (pt % 3 == 0) drawFlake(flakeY, pt * 0.08);
                if (barTick) bar.setProgress(Math.max(0f, (float) ((flakeY - cy) / 45.0)));
                if (flakeY <= cy + 1) {
                    explode();
                    departFrom = pos;
                    next(Phase.DEPART);
                }
            }
            case DEPART -> {
                double p = Math.min(1.0, pt / (double) DEPART_TICKS);
                move(departFrom.lerp(new Vec3(cx - 90, cy + 55, cz - 60), p * p));
                if (pt >= DEPART_TICKS) {
                    stop();
                    return false;
                }
            }
        }
        return true;
    }

    // ---------- снег ----------
    private void snow() {
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(cx, cy, cz) > 50 * 50) continue;
            level.sendParticles(ParticleTypes.SNOWFLAKE, p.getX(), p.getY() + 7, p.getZ(), 14, 9, 3, 9, 0.02);
        }
    }

    // ---------- Дед Мороз ----------
    private void spawnSanta() {
        sleigh = EntityType.SPRUCE_BOAT.create(level, EntitySpawnReason.EVENT);
        santa = EntityType.STRAY.create(level, EntitySpawnReason.EVENT);
        pos = new Vec3(cx + 80, cy + 40, cz);

        sleigh.setNoGravity(true);
        sleigh.setInvulnerable(true);
        sleigh.setSilent(true);
        sleigh.setPos(pos.x, pos.y, pos.z);

        santa.setNoAi(true);
        santa.setPersistenceRequired();
        santa.setInvulnerable(true);
        santa.setSilent(true);
        santa.setPos(pos.x, pos.y, pos.z);
        santa.setCustomName(Component.literal("Дед Мороз").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
        santa.setCustomNameVisible(true);
        santa.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.RED_WOOL)); // красный "колпак", не горит на солнце
        santa.setItemSlot(EquipmentSlot.CHEST, Loot.dyed(Items.LEATHER_CHESTPLATE, 0xCC1111));
        santa.setItemSlot(EquipmentSlot.LEGS, Loot.dyed(Items.LEATHER_LEGGINGS, 0xCC1111));
        santa.setItemSlot(EquipmentSlot.FEET, Loot.dyed(Items.LEATHER_BOOTS, 0x222222));
        santa.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BUNDLE)); // мешок

        level.addFreshEntity(sleigh);
        level.addFreshEntity(santa);
        santa.startRiding(sleigh);
    }

    private void move(Vec3 to) {
        Vec3 d = to.subtract(pos);
        pos = to;
        if (sleigh == null) return;
        sleigh.setPos(to.x, to.y, to.z);
        sleigh.setDeltaMovement(Vec3.ZERO);
        if (d.x * d.x + d.z * d.z > 1e-6) {
            float yaw = (float) (Mth.atan2(-d.x, d.z) * (180.0 / Math.PI));
            sleigh.setYRot(yaw);
            santa.setYRot(yaw);
            santa.setYHeadRot(yaw);
            santa.setYBodyRot(yaw);
        }
        if (pt % 2 == 0) {
            level.sendParticles(ParticleTypes.SNOWFLAKE, to.x, to.y, to.z, 6, 0.6, 0.3, 0.6, 0.02);
            level.sendParticles(ParticleTypes.END_ROD, to.x, to.y - 0.3, to.z, 1, 0.3, 0.1, 0.3, 0.01);
        }
    }

    private void dropGift() {
        RandomSource r = level.getRandom();
        Loot.Rarity rar = Loot.Rarity.roll(r, 55, 28, 13, 4);
        Gifts.spawn(level, pos.x, pos.y - 1.2, pos.z, rar);
    }

    // ---------- большая снежинка ----------
    private void flakePart(double x, double y, double z) {
        level.sendParticles(ParticleTypes.END_ROD, x, y, z, 1, 0, 0, 0, 0);
    }

    private void drawFlake(double y, double rot) {
        for (int arm = 0; arm < 6; arm++) {
            double a = rot + arm * Math.PI / 3;
            double dx = Math.cos(a), dz = Math.sin(a);
            for (double d = 0.5; d <= 6; d += 0.75) flakePart(cx + dx * d, y, cz + dz * d);
            for (double d : new double[] {2.5, 4.0}) {
                for (int s = -1; s <= 1; s += 2) {
                    double b = a + s * Math.PI / 4;
                    for (double e = 0.6; e <= 1.8; e += 0.6) {
                        flakePart(cx + dx * d + Math.cos(b) * e, y, cz + dz * d + Math.sin(b) * e);
                    }
                }
            }
        }
        level.sendParticles(ParticleTypes.SNOWFLAKE, cx, y, cz, 10, 3, 0.3, 3, 0.05);
    }

    private void explode() {
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, cx, cy + 1, cz, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.SNOWFLAKE, cx, cy + 1.5, cz, 400, 4, 1.5, 4, 0.4);
        level.sendParticles(ParticleTypes.END_ROD, cx, cy + 1.5, cz, 120, 3, 1, 3, 0.5);
        level.playSound(null, cx, cy, cz, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 4f, 1.2f);
        for (ServerPlayer p : level.players()) {
            double dx = p.getX() - cx, dz = p.getZ() - cz;
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > 16 || Math.abs(p.getY() - cy) > 20) continue;
            if (dist < 0.01) { dx = 1; dz = 0; dist = 1; }
            double s = 0.8 + 1.6 * (1 - Math.min(1, dist / 16));
            p.setDeltaMovement(dx / dist * s, 0.7, dz / dist * s);
            p.hurtMarked = true; // отправить клиенту скорость
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 100, 0)); // чтобы не получить урон от падения
        }
        bar.setProgress(0f);
    }

    @Override
    public void stop() {
        bar.removeAllPlayers();
        if (santa != null) santa.discard();
        if (sleigh != null) sleigh.discard();
    }
}
