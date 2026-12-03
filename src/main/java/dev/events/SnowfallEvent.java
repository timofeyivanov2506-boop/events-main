package dev.events;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Снегопад: вырастает снежная крепость с запечатанным Эндер-сундуком. 3 минуты идёт снегопад,
 * с неба волнами падают снежинки с лутом. Потом падает гигантская снежинка, взрывается,
 * ломает лёд и сундук открывается (ещё на 3 минуты). Потом крепость исчезает.
 */
public class SnowfallEvent implements GameEvent {
    // ---- настройки (20 тиков = 1 секунда) ----
    static final int SNOW_TICKS = 3600;     // снегопад до открытия сундука
    static final int OPEN_TICKS = 3600;     // сколько сундук остаётся открытым
    static final int FLAKE_FALL = 45;       // падение гигантской снежинки
    static final int WAVE_MIN = 220;        // пауза между волнами подарков (тики)
    static final int WAVE_RANDOM = 140;
    static final int[] DROP_WEIGHTS = {10, 55, 32, 3};   // лут со снежинок: обычный/редкий/эпик/легенда
    static final int[] CHEST_WEIGHTS = {0, 15, 45, 40};  // лут в сундуке

    enum Phase { SNOW, FLAKE, OPEN }

    private static final class Drop { double x, y, z, rot; int landY; }
    private static final class Deco { double x, y, z, rot, speed; int id; }

    private final ServerLevel level;
    private final int bx, by, bz;
    private final double cx, cz;
    private final BlockPos chestPos;
    private final List<BlockPos> cage = new ArrayList<>();
    private final Set<BlockPos> structure = new HashSet<>();
    private final Map<BlockPos, BlockState> saved = new HashMap<>();
    private final LootChest loot;
    private final ServerBossEvent bar = new ServerBossEvent(
        Component.literal("Снегопад"), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);
    private final List<Drop> drops = new ArrayList<>();
    private final List<Deco> decos = new ArrayList<>();

    private Phase phase = Phase.SNOW;
    private int t = 0;
    private int nextWave = 100;
    private double flakeY;
    private boolean open = false;

    public SnowfallEvent(ServerPlayer player) {
        this.level = (ServerLevel) player.level();
        BlockPos p = player.blockPosition();
        this.bx = p.getX();
        this.by = p.getY();
        this.bz = p.getZ();
        this.cx = bx + 0.5;
        this.cz = bz + 0.5;
        this.chestPos = new BlockPos(bx, by + 3, bz);

        pushPlayersOut();
        build();
        this.loot = LootChest.generate(level, 34 + level.getRandom().nextInt(9),
            CHEST_WEIGHTS[0], CHEST_WEIGHTS[1], CHEST_WEIGHTS[2], CHEST_WEIGHTS[3]);
        updateBarPlayers();

        level.playSound(null, cx, by, cz, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2f, 0.6f);
        level.sendParticles(ParticleTypes.SNOWFLAKE, cx, by + 2, cz, 300, 5, 2, 5, 0.3);
        EventsMod.tell(level, cx, by, cz, 100,
            Component.literal("❄ Начался снегопад! Сундук откроется через 3 минуты.").withStyle(ChatFormatting.AQUA));
    }

    // ---------- постройка ----------
    private void pushPlayersOut() {
        for (ServerPlayer pl : level.players()) {
            double dx = pl.getX() - cx, dz = pl.getZ() - cz;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > 9.5 || Math.abs(pl.getY() - by) > 8) continue;
            if (d < 0.5) {
                double a = level.getRandom().nextDouble() * Math.PI * 2;
                dx = Math.cos(a);
                dz = Math.sin(a);
                d = 1;
            }
            double nx = cx + dx / d * 11, nz = cz + dz / d * 11;
            int ny = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(nx), Mth.floor(nz));
            pl.connection.teleport(nx, ny, nz, pl.getYRot(), pl.getXRot());
        }
    }

    private void set(BlockPos pos, BlockState state) {
        BlockPos p = pos.immutable();
        saved.putIfAbsent(p, level.getBlockState(p));
        structure.add(p);
        level.setBlock(p, state, 2);
    }

    private void build() {
        RandomSource r = level.getRandom();
        BlockState snow = Blocks.SNOW_BLOCK.defaultBlockState();
        BlockState packed = Blocks.PACKED_ICE.defaultBlockState();
        int[] radii = {7, 5, 3};
        for (int k = 0; k < 3; k++) {
            int rad = radii[k];
            for (int dx = -rad; dx <= rad; dx++) {
                for (int dz = -rad; dz <= rad; dz++) {
                    int d2 = dx * dx + dz * dz;
                    if (d2 > rad * rad + 1) continue;
                    boolean edge = d2 > (rad - 1) * (rad - 1);
                    BlockState s = ((edge && r.nextInt(3) > 0) || r.nextInt(8) == 0) ? packed : snow;
                    BlockPos pos = new BlockPos(bx + dx, by + k, bz + dz);
                    set(pos, s);
                    if (k == 0) { // "юбка" вниз, чтобы не висело в воздухе
                        for (int d = 1; d <= 6; d++) {
                            BlockPos q = pos.below(d);
                            if (!level.getBlockState(q).canBeReplaced()) break;
                            set(q, snow);
                        }
                    }
                }
            }
        }
        // 4 ледяные башни с фонарями
        for (int sx : new int[] {-4, 4}) {
            for (int sz : new int[] {-4, 4}) {
                for (int k = 1; k <= 4; k++) set(new BlockPos(bx + sx, by + k, bz + sz), packed);
                set(new BlockPos(bx + sx, by + 5, bz + sz), Blocks.SEA_LANTERN.defaultBlockState());
            }
        }
        // сундук и ледяная клетка вокруг него
        set(chestPos, Blocks.ENDER_CHEST.defaultBlockState().setValue(EnderChestBlock.FACING, Direction.SOUTH));
        int[][] c = {{1, 3, 0}, {-1, 3, 0}, {0, 3, 1}, {0, 3, -1}, {0, 4, 0}};
        for (int[] o : c) {
            BlockPos q = new BlockPos(bx + o[0], by + o[1], bz + o[2]);
            set(q, Blocks.BLUE_ICE.defaultBlockState());
            cage.add(q);
        }
    }

    // ---------- интерфейс ивента ----------
    @Override
    public boolean protects(Level l, BlockPos p) {
        return l == level && structure.contains(p);
    }

    @Override
    public boolean interact(Level l, BlockPos p, ServerPlayer player) {
        if (l != level || !p.equals(chestPos)) return false;
        if (!open) {
            player.displayClientMessage(Component.literal("Сундук запечатан льдом! Он откроется, когда закончится снегопад.")
                .withStyle(ChatFormatting.AQUA), true);
            return true;
        }
        player.openMenu(new SimpleMenuProvider(
            (id, inv, pl) -> HiddenChestMenu.create(id, inv, loot),
            Component.literal("Сокровища снегопада")));
        return true;
    }

    private void updateBarPlayers() {
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(cx, by, cz) < 100 * 100) bar.addPlayer(p);
            else bar.removePlayer(p);
        }
    }

    private static String fmt(int ticks) {
        int s = Math.max(0, ticks) / 20;
        return String.format("%d:%02d", s / 60, s % 60);
    }

    @Override
    public boolean tick(MinecraftServer server) {
        t++;
        if (t % 20 == 0) updateBarPlayers();
        RandomSource r = level.getRandom();

        switch (phase) {
            case SNOW -> {
                snowParticles();
                if (t % 8 == 0 && decos.size() < 10) spawnDeco();
                tickDecos();
                if (t >= nextWave) {
                    spawnWave();
                    nextWave = t + WAVE_MIN + r.nextInt(WAVE_RANDOM);
                }
                if (t % 5 == 0) {
                    bar.setName(Component.literal("Снегопад — сундук откроется через " + fmt(SNOW_TICKS - t)));
                    bar.setProgress(Math.max(0f, 1f - t / (float) SNOW_TICKS));
                }
                if (t >= SNOW_TICKS - FLAKE_FALL) {
                    flakeY = by + 4.5 + FLAKE_FALL;
                    bar.setColor(BossEvent.BossBarColor.PINK);
                    bar.setName(Component.literal("Берегись! Падает гигантская снежинка!"));
                    EventsMod.tell(level, cx, by, cz, 100,
                        Component.literal("❄ С неба падает огромная снежинка! Отойдите от крепости!").withStyle(ChatFormatting.AQUA));
                    phase = Phase.FLAKE;
                }
            }
            case FLAKE -> {
                snowParticles();
                tickDecos();
                flakeY -= 1.0;
                if (t % 3 == 0) flake(cx, flakeY, cz, t * 0.08, 6, 0.75, true);
                if (t % 5 == 0) bar.setProgress(Math.max(0f, (float) ((flakeY - by - 4.5) / FLAKE_FALL)));
                if (flakeY <= by + 4.5) {
                    explode();
                    phase = Phase.OPEN;
                }
            }
            case OPEN -> {
                int remaining = SNOW_TICKS + OPEN_TICKS - t;
                if (t % 5 == 0) {
                    bar.setName(Component.literal("Сундук открыт — закроется через " + fmt(remaining)));
                    bar.setProgress(Math.max(0f, remaining / (float) OPEN_TICKS));
                }
                if (remaining <= 0) {
                    stop();
                    return false;
                }
            }
        }
        tickDrops();
        HiddenChestMenu.tickViewers(level, loot);
        return true;
    }

    // ---------- снег и декоративные снежинки ----------
    private void snowParticles() {
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(cx, by, cz) > 50 * 50) continue;
            level.sendParticles(ParticleTypes.SNOWFLAKE, p.getX(), p.getY() + 7, p.getZ(), 14, 9, 3, 9, 0.02);
        }
    }

    private void spawnDeco() {
        RandomSource r = level.getRandom();
        double a = r.nextDouble() * Math.PI * 2, rad = r.nextDouble() * 24;
        Deco d = new Deco();
        d.x = cx + Math.cos(a) * rad;
        d.z = cz + Math.sin(a) * rad;
        d.y = by + 30 + r.nextInt(12);
        d.speed = 0.3 + r.nextDouble() * 0.2;
        d.id = r.nextInt(4);
        decos.add(d);
    }

    private void tickDecos() {
        Iterator<Deco> it = decos.iterator();
        while (it.hasNext()) {
            Deco d = it.next();
            d.y -= d.speed;
            d.rot += 0.1;
            if (d.y < by + 1) { it.remove(); continue; }
            if ((t + d.id) % 4 == 0) flake(d.x, d.y, d.z, d.rot, 1.2, 0.6, false);
        }
    }

    // ---------- снежинки с лутом ----------
    private void spawnWave() {
        RandomSource r = level.getRandom();
        int n = 1 + (r.nextInt(3) == 0 ? 1 : 0);
        boolean any = false;
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, rad = 9 + r.nextDouble() * 11;
            double x = cx + Math.cos(a) * rad, z = cz + Math.sin(a) * rad;
            BlockPos bp = BlockPos.containing(x, by, z);
            if (!level.hasChunkAt(bp)) continue;
            Drop d = new Drop();
            d.x = x;
            d.z = z;
            d.landY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bp.getX(), bp.getZ());
            d.y = d.landY + 45;
            drops.add(d);
            any = true;
        }
        if (any) {
            EventsMod.hint(level, cx, by, cz, 60,
                Component.literal("❄ С неба падает снежинка с подарком!").withStyle(ChatFormatting.AQUA));
        }
    }

    private void tickDrops() {
        Iterator<Drop> it = drops.iterator();
        while (it.hasNext()) {
            Drop d = it.next();
            d.y -= 0.7;
            d.rot += 0.15;
            if (d.y <= d.landY + 1.2) {
                land(d);
                it.remove();
                continue;
            }
            if (t % 2 == 0) {
                flake(d.x, d.y, d.z, d.rot, 2.2, 0.55, true);
                level.sendParticles(ParticleTypes.FIREWORK, d.x, d.y, d.z, 2, 0.2, 0.2, 0.2, 0.02);
            }
            if (t % 10 == 0) { // метка места падения
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    level.sendParticles(ParticleTypes.SNOWFLAKE, d.x + Math.cos(a) * 1.2, d.landY + 0.2, d.z + Math.sin(a) * 1.2, 1, 0, 0, 0, 0);
                }
            }
        }
    }

    private void land(Drop d) {
        RandomSource r = level.getRandom();
        level.sendParticles(ParticleTypes.SNOWFLAKE, d.x, d.landY + 0.5, d.z, 40, 0.6, 0.4, 0.6, 0.15);
        level.sendParticles(ParticleTypes.END_ROD, d.x, d.landY + 0.5, d.z, 15, 0.5, 0.4, 0.5, 0.1);
        level.sendParticles(ParticleTypes.FIREWORK, d.x, d.landY + 0.5, d.z, 20, 0.5, 0.4, 0.5, 0.1);
        level.playSound(null, d.x, d.landY, d.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 2f, 1.2f);
        int n = 1 + (r.nextInt(100) < 35 ? 1 : 0);
        for (int i = 0; i < n; i++) {
            Loot.Rarity rar = Loot.Rarity.roll(r, DROP_WEIGHTS);
            ItemStack s = Loot.reward(rar, level.registryAccess(), r);
            ItemEntity e = new ItemEntity(level, d.x, d.landY + 0.4, d.z, s);
            e.setDeltaMovement((r.nextDouble() - 0.5) * 0.2, 0.2, (r.nextDouble() - 0.5) * 0.2);
            e.setGlowingTag(true);
            level.addFreshEntity(e);
        }
    }

    // ---------- рисование снежинки частицами ----------
    private void part(double x, double y, double z) {
        level.sendParticles(ParticleTypes.END_ROD, x, y, z, 1, 0, 0, 0, 0);
    }

    private void flake(double x, double y, double z, double rot, double radius, double step, boolean branches) {
        part(x, y, z);
        for (int arm = 0; arm < 6; arm++) {
            double a = rot + arm * Math.PI / 3;
            double dx = Math.cos(a), dz = Math.sin(a);
            for (double d = step; d <= radius + 1e-6; d += step) part(x + dx * d, y, z + dz * d);
            if (branches) {
                for (double f : new double[] {0.4, 0.65}) {
                    for (int s = -1; s <= 1; s += 2) {
                        double b = a + s * Math.PI / 4;
                        for (double e = step; e <= radius * 0.3 + 1e-6; e += step) {
                            part(x + dx * radius * f + Math.cos(b) * e, y, z + dz * radius * f + Math.sin(b) * e);
                        }
                    }
                }
            }
        }
    }

    // ---------- взрыв гигантской снежинки ----------
    private void explode() {
        double ey = by + 4.5;
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, cx, ey, cz, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.SNOWFLAKE, cx, ey, cz, 400, 4, 1.5, 4, 0.4);
        level.sendParticles(ParticleTypes.END_ROD, cx, ey, cz, 120, 3, 1, 3, 0.5);
        level.playSound(null, cx, ey, cz, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 4f, 1.2f);

        for (BlockPos q : cage) {
            level.destroyBlock(q, false);
            structure.remove(q);
        }
        level.blockEvent(chestPos, Blocks.ENDER_CHEST, 1, 1); // открыть крышку
        open = true;
        decos.clear();

        for (ServerPlayer p : level.players()) {
            double dx = p.getX() - cx, dz = p.getZ() - cz;
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > 16 || Math.abs(p.getY() - ey) > 20) continue;
            if (dist < 0.01) { dx = 1; dz = 0; dist = 1; }
            double s = 0.8 + 1.6 * (1 - Math.min(1, dist / 16));
            p.setDeltaMovement(dx / dist * s, 0.7, dz / dist * s);
            p.hurtMarked = true; // отправить скорость клиенту
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 100, 0)); // без урона от падения
        }

        bar.setColor(BossEvent.BossBarColor.GREEN);
        bar.setProgress(1f);
        EventsMod.tell(level, cx, by, cz, 100,
            Component.literal("✦ Лёд разбит! Сундук открыт!").withStyle(ChatFormatting.GREEN));
    }

    @Override
    public void stop() {
        HiddenChestMenu.closeViewers(level, loot);
        bar.removeAllPlayers();
        for (Map.Entry<BlockPos, BlockState> e : saved.entrySet()) level.setBlock(e.getKey(), e.getValue(), 2);
        level.sendParticles(ParticleTypes.POOF, cx, by + 3, cz, 80, 3, 2, 3, 0.1);
    }
}
