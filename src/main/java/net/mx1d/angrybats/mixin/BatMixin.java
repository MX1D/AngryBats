package net.mx1d.angrybats.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Bat.class)
public abstract class BatMixin extends AmbientCreature {
    @Unique private static final TargetingConditions WAKE_RANGE = TargetingConditions.forCombat().range(4.0);
    @Unique private static final double CHASE_RANGE = 16.0;
    @Unique private static final double SPEED = 0.3;
    @Unique private static final float DAMAGE = 2.0F;
    @Unique private static final int BITE_COOLDOWN = 20;
    @Unique private static final int LOSE_SIGHT_TICKS = 100;

    @Unique private boolean wasFlying;
    @Unique private boolean justLanded;
    @Unique private int unseenTicks;
    @Unique private int biteCooldown;

    protected BatMixin(EntityType<? extends AmbientCreature> type, Level level) {
        super(type, level);
    }

    @Shadow
    public abstract boolean isResting();

    @Inject(
        method = "customServerAiStep",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ambient/Bat;setResting(Z)V", ordinal = 0)
    )
    private void getAngry(ServerLevel level, CallbackInfo ci) {
        if (justLanded) return;

        setTarget(level.getNearestPlayer(WAKE_RANGE, this));
        unseenTicks = 0;
        biteCooldown = 0;
    }

    @Inject(method = "customServerAiStep", at = @At("HEAD"), cancellable = true)
    private void chase(ServerLevel level, CallbackInfo ci) {
        justLanded = isResting() && wasFlying;
        wasFlying = !isResting();
        if (isResting()) return;

        LivingEntity target = getTarget();
        if (target == null || target.level() != level || isUnderWater() || !closerThan(target, CHASE_RANGE)) {
            setTarget(null);
            return;
        }

        boolean seen = getSensing().hasLineOfSight(target);
        unseenTicks = seen ? 0 : unseenTicks + 1;
        if (unseenTicks > LOSE_SIGHT_TICKS) {
            setTarget(null);
            return;
        }

        if (biteCooldown > 0) biteCooldown--;
        if (biteCooldown == 0 && seen && isWithinMeleeAttackRange(target)) bite(level, target);
        flyAt(target);
        ci.cancel();
    }

    @Unique
    private void bite(ServerLevel level, LivingEntity target) {
        biteCooldown = BITE_COOLDOWN;
        DamageSource source = damageSources().mobAttack(this);
        if (target.hurtServer(level, source, DAMAGE)) EnchantmentHelper.doPostAttackEffects(level, target, source);
    }

    @Unique
    private void flyAt(LivingEntity target) {
        Vec3 path = target.position().subtract(position()).horizontal().normalize().scale(SPEED);
        double climb = Math.clamp(target.getEyeY() - getBbHeight() - getY(), -SPEED, SPEED);
        if (biteCooldown > BITE_COOLDOWN / 2) {
            path = path.reverse();
            climb = SPEED / 2;
        }

        Vec3 movement = getDeltaMovement().lerp(path, 0.3);
        setDeltaMovement(movement.x, climb, movement.z);
        lookAt(target, 30.0F, 30.0F);
    }
}
