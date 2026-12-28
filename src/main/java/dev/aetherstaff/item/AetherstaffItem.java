package dev.aetherstaff.item;

import dev.aetherstaff.network.CutsceneS2CPayload;
import dev.aetherstaff.server.ServerScheduler;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RaycastContext;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * The staff. Right-click and hold to charge, release to cast.
 *
 * Ten percent of the work is here; the other ninety is in the particle calls.
 */
public class AetherstaffItem extends Item {

    /** Ticks of right-click needed for a full charge. */
    public static final int CHARGE_TICKS = 60;

    /** How far the beam reaches before it gives up and detonates in mid air. */
    private static final float RANGE = 64.0F;

    /** Index 0 = Spark, 1 = Lance, 2 = Cataclysm. */
    private static final float[] RADIUS = { 3.0F, 5.0F, 11.0F };
    private static final float[] DAMAGE = { 14.0F, 26.0F, 55.0F };
    private static final int[] COOLDOWN = { 30, 70, 160 };
    private static final int[] LEVITATION = { 0, 24, 70 };
    private static final int[] CUTSCENE_TICKS = { 0, 22, 64 };

    /** Damage on the outer rings, and the floor the distance falloff can reach. */
    private static final float ECHO_DAMAGE = 4.0F;
    private static final float MIN_FALLOFF = 0.45F;

    /** Ticks between releasing the button and the blast actually landing. */
    private static final int BLAST_DELAY = 4;

    /** Players further away than this do not get the cutscene packet. */
    private static final double CUTSCENE_RANGE = 64.0;

    public AetherstaffItem(Settings settings) {
        super(settings);
    }

    // ------------------------------------------------------------------ charging

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (user.getItemCooldownManager().isCoolingDown(this)) {
            return TypedActionResult.fail(stack);
        }

        user.setCurrentHand(hand);

        if (world instanceof ServerWorld serverWorld) {
            serverWorld.playSound(null, user.getX(), user.getY(), user.getZ(),
                    SoundEvents.BLOCK_BEACON_POWER_SELECT, SoundCategory.PLAYERS, 0.55F, 1.5F);
        }
        return TypedActionResult.consume(stack);
    }

    @Override
    public int getMaxUseTime(ItemStack stack, LivingEntity user) {
        return 72000;
    }

    @Override
    public UseAction getUseAction(ItemStack stack) {
        return UseAction.BOW;
    }

    @Override
    public void usageTick(World world, LivingEntity user, ItemStack stack, int remainingUseTicks) {
        if (!(world instanceof ServerWorld serverWorld)) {
            return;
        }

        int elapsed = getMaxUseTime(stack, user) - remainingUseTicks;
        float charge = Math.min(1.0F, elapsed / (float) CHARGE_TICKS);

        // A slow spiral around the head of the staff. Three motes instead of two once the
        // cataclysm is guaranteed, so the last seconds read as "this is going to be big".
        if (elapsed > 0 && elapsed % 4 == 0) {
            Vec3d tip = staffTip(user, 1.5);
            int motes = charge >= 0.85F ? 3 : 2;
            double radius = 0.85 - 0.4 * charge;
            for (int i = 0; i < motes; i++) {
                double angle = elapsed * 0.55 + (i * MathHelper.TAU / motes);
                double px = tip.x + Math.cos(angle) * radius;
                double pz = tip.z + Math.sin(angle) * radius;
                double py = tip.y + Math.sin(elapsed * 0.22) * 0.16;
                serverWorld.spawnParticles(
                        charge >= 0.85F ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.ENCHANT,
                        px, py, pz, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }

        if (elapsed > 0 && elapsed % 6 == 0) {
            serverWorld.playSound(null, user.getX(), user.getY(), user.getZ(),
                    SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS,
                    0.22F + charge * 0.28F, 0.85F + charge * 0.9F);
        }

        // The action bar is the real charge meter. Works with particles switched off.
        if (elapsed > 0 && elapsed % 5 == 0 && user instanceof ServerPlayerEntity player) {
            player.sendMessage(Text.translatable("message.aetherstaff.charge",
                    Math.round(charge * 100.0F)), true);
        }
    }

    @Override
    public void onStoppedUsing(ItemStack stack, World world, LivingEntity user, int remainingUseTicks) {
        if (!(world instanceof ServerWorld serverWorld)) {
            return;
        }
        if (!(user instanceof ServerPlayerEntity player) || !player.isAlive()) {
            return;
        }

        int elapsed = getMaxUseTime(stack, user) - remainingUseTicks;
        if (elapsed < 4) {
            return;
        }

        cast(serverWorld, player, stack, Math.min(1.0F, elapsed / (float) CHARGE_TICKS));
    }

    // ------------------------------------------------------------------ casting

    private void cast(ServerWorld world, ServerPlayerEntity player, ItemStack stack, float charge) {
        int tier = charge >= 0.85F ? 2 : charge >= 0.4F ? 1 : 0;

        Vec3d start = player.getEyePos();
        Vec3d direction = player.getRotationVec(1.0F);
        Vec3d reach = start.add(direction.multiply(RANGE));

        BlockHitResult hit = world.raycast(new RaycastContext(start, reach,
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player));
        Vec3d impact = hit.getType() == HitResult.Type.MISS ? reach : hit.getPos();

        drawBeam(world, start, impact, tier);
        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ITEM_TRIDENT_THUNDER, SoundCategory.PLAYERS,
                tier == 0 ? 0.45F : 0.7F, tier == 2 ? 0.85F : 1.15F);

        stack.damage(1, player, EquipmentSlot.MAINHAND);
        player.getItemCooldownManager().set(this, COOLDOWN[tier]);

        if (tier == 0) {
            detonate(world, player, tier, impact);
            return;
        }

        // The cutscene starts now and the blast lands four ticks later, so the white impact
        // frames on the client line up with the tick the damage is actually dealt.
        BlockPos pos = BlockPos.ofFloored(impact.x, impact.y, impact.z);
        for (ServerPlayerEntity viewer : world.getPlayers()) {
            if (viewer.squaredDistanceTo(impact) < CUTSCENE_RANGE * CUTSCENE_RANGE) {
                ServerPlayNetworking.send(viewer, new CutsceneS2CPayload(tier, pos, CUTSCENE_TICKS[tier]));
            }
        }

        // A short inward suck just before the hit. Reads as a breath being taken.
        world.spawnParticles(ParticleTypes.REVERSE_PORTAL, impact.x, impact.y, impact.z,
                14, 0.3, 0.3, 0.3, 0.05);

        ServerScheduler.schedule(BLAST_DELAY, () -> detonate(world, player, tier, impact));
    }

    private static void detonate(ServerWorld world, ServerPlayerEntity caster, int tier, Vec3d impact) {
        float radius = RADIUS[tier];
        float baseDamage = DAMAGE[tier];

        world.spawnParticles(ParticleTypes.FLASH, impact.x, impact.y, impact.z, 1, 0.0, 0.0, 0.0, 0.0);

        if (tier >= 1) {
            world.spawnParticles(ParticleTypes.EXPLOSION, impact.x, impact.y, impact.z, 1, 0.0, 0.0, 0.0, 0.0);
        }
        if (tier == 2) {
            world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, impact.x, impact.y, impact.z,
                    1, 0.0, 0.0, 0.0, 0.0);
            world.spawnParticles(ParticleTypes.SONIC_BOOM, impact.x, impact.y, impact.z,
                    1, 0.0, 0.0, 0.0, 0.0);
            world.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, impact.x, impact.y + 0.4, impact.z,
                    40, 1.2, 0.8, 1.2, 0.35);
            world.spawnParticles(ParticleTypes.REVERSE_PORTAL, impact.x, impact.y + 0.6, impact.z,
                    30, 1.6, 1.0, 1.6, 0.12);

            world.playSound(null, impact.x, impact.y, impact.z,
                    SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 0.6F, 1.2F);
            world.playSound(null, impact.x, impact.y, impact.z,
                    SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 0.5F, 1.4F);
        }

        // Flat rings on the ground plane, filling in the shape of the blast.
        ring(world, ParticleTypes.SOUL_FIRE_FLAME, impact, 2.4, 26, 0.15);
        if (tier >= 1) {
            ring(world, ParticleTypes.END_ROD, impact, 3.6, 40, 0.2);
        }
        if (tier == 2) {
            ring(world, ParticleTypes.END_ROD, impact, 6.4, 64, 0.2);
            ring(world, ParticleTypes.ELECTRIC_SPARK, impact, 9.0, 80, 0.25);

            ServerScheduler.schedule(4, () -> echo(world, caster, impact, 8.0));
            ServerScheduler.schedule(8, () -> echo(world, caster, impact, 11.0));
            ServerScheduler.schedule(12, () -> echo(world, caster, impact, 14.0));
        } else if (tier == 1) {
            ServerScheduler.schedule(4, () -> echo(world, caster, impact, 5.5));
        }

        Box box = new Box(impact.x - radius, impact.y - radius - 0.5, impact.z - radius,
                impact.x + radius, impact.y + radius + 0.5, impact.z + radius);

        List<LivingEntity> targets = world.getEntitiesByClass(LivingEntity.class, box,
                entity -> entity.isAlive() && entity != caster && !entity.isTeammate(caster));

        for (LivingEntity target : targets) {
            double squared = target.squaredDistanceTo(impact);
            if (squared > radius * radius) {
                continue;
            }

            double distance = Math.sqrt(squared);
            float falloff = Math.max(MIN_FALLOFF, 1.0F - 0.55F * (float) (distance / radius));
            target.damage(world, world.getDamageSources().magic(), baseDamage * falloff);

            double nx = distance < 0.05 ? 0.0 : (target.getX() - impact.x) / distance;
            double nz = distance < 0.05 ? 1.0 : (target.getZ() - impact.z) / distance;
            target.takeKnockback(0.4 + 0.35 * tier, nx, nz);

            if (LEVITATION[tier] > 0) {
                target.addStatusEffect(new StatusEffectInstance(StatusEffects.LEVITATION,
                        LEVITATION[tier], tier == 2 ? 1 : 0), caster);
            }
            target.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 100 + tier * 70, 0), caster);

            if (tier == 2) {
                target.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 200, 1), caster);
                target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 160, 1), caster);
                target.setOnFireFor(6.0F);
            }
        }

        if (tier == 2 && caster.isAlive()) {
            caster.heal(8.0F);
            caster.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 400, 1));
            caster.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 120, 0));
            caster.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 120, 0));
            caster.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 80, 0));
        }
    }

    /** A small damage pulse and a pair of expanding rings, a few ticks after the main hit. */
    private static void echo(ServerWorld world, ServerPlayerEntity caster, Vec3d center, double radius) {
        ring(world, ParticleTypes.END_ROD, center, radius, Math.max(24, (int) (radius * 7.0)), 0.25);
        ring(world, ParticleTypes.SOUL_FIRE_FLAME, center, radius * 0.72, Math.max(18, (int) (radius * 5.0)), 0.12);

        Box box = new Box(center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);

        List<LivingEntity> targets = world.getEntitiesByClass(LivingEntity.class, box,
                entity -> entity.isAlive() && entity != caster && !entity.isTeammate(caster)
                        && entity.squaredDistanceTo(center) <= radius * radius);

        for (LivingEntity target : targets) {
            target.damage(world, world.getDamageSources().magic(), ECHO_DAMAGE);
            target.takeKnockback(0.25, (target.getX() - center.x) / radius, (target.getZ() - center.z) / radius);
        }
    }

    private static void drawBeam(ServerWorld world, Vec3d start, Vec3d impact, int tier) {
        Vec3d delta = impact.subtract(start);
        double length = delta.length();
        if (length < 0.1) {
            return;
        }

        Vec3d step = delta.multiply(1.0 / length);
        double spacing = tier == 0 ? 0.9 : 0.55;
        int index = 0;

        for (double d = 1.0; d < length; d += spacing) {
            Vec3d point = start.add(step.multiply(d));
            world.spawnParticles(ParticleTypes.END_ROD, point.x, point.y, point.z, 1, 0.01, 0.01, 0.01, 0.0);

            if (tier >= 1 && index % 3 == 0) {
                world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, point.x, point.y, point.z,
                        1, 0.12, 0.12, 0.12, 0.0);
            }
            if (tier == 2 && index % 9 == 0) {
                world.spawnParticles(ParticleTypes.SWEEP_ATTACK, point.x, point.y, point.z, 1, 0.0, 0.0, 0.0, 0.0);
            }
            index++;
        }
    }

    private static void ring(ServerWorld world, ParticleEffect effect, Vec3d center, double radius,
                             int points, double yOffset) {
        for (int i = 0; i < points; i++) {
            double angle = (i / (double) points) * MathHelper.TAU;
            double x = center.x + Math.cos(angle) * radius;
            double z = center.z + Math.sin(angle) * radius;
            world.spawnParticles(effect, x, center.y + yOffset, z, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    /** Where the head of the staff sits relative to the player's eyes. */
    private static Vec3d staffTip(LivingEntity user, double forward) {
        return user.getEyePos()
                .add(user.getRotationVec(1.0F).multiply(forward))
                .add(0.0, -0.22, 0.0);
    }

    @Override
    public void appendTooltip(ItemStack stack, Item.TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.aetherstaff.tooltip.charge").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("item.aetherstaff.tooltip.tier").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("item.aetherstaff.tooltip.note").formatted(Formatting.DARK_GRAY));
    }
}
