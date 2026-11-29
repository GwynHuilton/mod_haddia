package com.razlom.combat;

import com.razlom.entity.RiftEnemy;
import com.razlom.net.Messages;
import com.razlom.run.LegendaryWeapon;
import com.razlom.run.RiftClass;
import com.razlom.run.Run;
import com.razlom.run.RunManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class ClassAbilities {
    private static final ResourceLocation WARP = ResourceLocation.fromNamespaceAndPath("razlom", "space_warp");
    private static final List<EntityType<? extends Mob>> ALLIES = List.of(EntityType.WOLF, EntityType.SKELETON, EntityType.IRON_GOLEM);
    private record Ally(Mob mob, long expires) {}
    private record Field(Vec3 pos, long expires, float strength, double radius) {}
    private record Toxin(long expires, float damage) {}
    private record Aim(Vec3 point, Vec3 end, List<LivingEntity> targets) {}

    private final Run run;
    private final List<Ally> allies = new ArrayList<>();
    private final List<Field> fields = new ArrayList<>();
    private final Map<LivingEntity,Toxin> toxins = new HashMap<>();
    private final Map<LivingEntity,Long> warps = new HashMap<>();
    private static final int GUARD_TICKS = 26;
    private long guardUntil, counterUntil, spindleReady;
    private boolean watchbladeArmed;
    public boolean counterWindow() { return run.level().getGameTime() < counterUntil; }
    private int nextAlly;

    ClassAbilities(Run run) { this.run = run; }

    void strike(ServerPlayer p, int step, boolean dashStrike) {
        RiftClass type = run.combatClass();
        var kind = dashStrike ? Damage.Kind.DASH_STRIKE : Damage.Kind.STRIKE;
        var stats = run.equipment().stats();
        boolean finisher = step == 2;
        float damage = finisher ? stats.finisher() : stats.hit();
        var legend = run.equipment().legend();
        if (type == RiftClass.SWORD) {
            var shape = new AttackShape.Arc(p.getX(), p.getY(), p.getZ(), p.getYRot(), stats.angle(), stats.reach());
            if (finisher) run.hazards().onFinisher(p, shape);
            boolean counter = legend == LegendaryWeapon.WATCHBLADE && watchbladeArmed && counterWindow();
            if (strikeArea(p, shape, counter ? damage * 1.35f : damage, kind, finisher, 0) && counter) {
                watchbladeArmed = false;
            }
            return;
        }

        if (type == RiftClass.ARCHER) {
            var bow = run.archerBow();
            var shot = aim(p, stats.reach(), bow.aimWidth());
            Vec3 end = shot.point;
            if (!shot.targets.isEmpty()) {
                var enemy = shot.targets.getFirst();
                if (hit(p, enemy, damage, kind, false)) {
                    if (legend == LegendaryWeapon.UMBRA_NEEDLE && shot.targets.size() > 1 && RunManager.get(p) == run) {
                        var second = shot.targets.get(1);
                        end = second.getBoundingBox().getCenter();
                        hit(p, second, damage * .5f, kind, false);
                    }
                    fireStrike(p, enemy);
                }
            }
            if (finisher) run.hazards().onFinisherShot(p, p.getEyePosition(), end);
            run.hazards().onProjectile(p, p.getEyePosition(), end);
            trail(p, end, false);
        } else {
            var shot = aim(p, 17, .30);
            trail(p, shot.point, true);
            var point = shot.point;
            var staff = run.mageStaff();
            float radius = finisher ? stats.finisherReach() : stats.reach();
            var shape = new AttackShape.Circle(point.x, point.y - .65, point.z, radius);
            if (finisher) run.hazards().onFinisher(p, shape);
            if (staff.slowTicks() > 0) {
                for (Vec3 particle : shape.telegraphPoints(1.25)) {
                    run.level().sendParticles(ParticleTypes.END_ROD, particle.x, particle.y, particle.z,
                            1, 0, 0, 0, 0);
                }
            }
            boolean hit = strikeArea(p, shape, damage, kind, finisher, staff.slowTicks());
            long now = run.level().getGameTime();
            if (hit && finisher && legend == LegendaryWeapon.VOID_SPINDLE && now >= spindleReady && RunManager.get(p) == run) {
                spindleReady = now + 60;
                field(point, .65f, 3.25);
            }
        }
    }

    void special(ServerPlayer p) {
        var type = run.combatClass();
        long now = run.level().getGameTime();
        if (type == RiftClass.SWORD) {
            guardUntil = now + GUARD_TICKS;
            run.fx(Messages.Fx.at(Messages.FX_GUARD_POSE, p.getId(), 0, 0, GUARD_TICKS));
            run.fx(Messages.Fx.at(Messages.FX_SHIELD, p.getX(), p.getY() + 1, p.getZ(), 0));
            strikeArea(p, new AttackShape.Arc(p.getX(), p.getY(), p.getZ(), p.getYRot(), 95, 3.5f),
                    6, Damage.Kind.SPECIAL, true, 0);
            return;
        }
        if (type == RiftClass.ARCHER) {
            var aim = aim(p, run.archerBow().specialReach(), .65);
            run.hazards().onProjectile(p, p.getEyePosition(), aim.end);
            trail(p, aim.end, false);
            // Точка попадания ограничивается первой стеной даже для пробивающего выстрела.
            for (var enemy : aim.targets.stream().limit(3).toList()) hit(p, enemy, 8.5f, Damage.Kind.SPECIAL, true);
            return;
        }
        var aim = aim(p, 19, .35);
        Vec3 point = aim.targets.isEmpty() ? spellPoint(p, aim.point) : aim.point;
        RiftClass.Branch branch = run.branch();
        if (branch == RiftClass.Branch.SUMMON) summon(p, point);
        else if (branch == RiftClass.Branch.VOID) field(point, 1);
        else if (branch == RiftClass.Branch.SPACE) portal(p, point, 1);
        else {
            trail(p, point, true);
            strikeArea(p, new AttackShape.Circle(point.x, point.y - .65, point.z, 2.65f), 7, Damage.Kind.SPECIAL, true, 0);
            return;
        }
        var target = aim.targets.isEmpty() ? null : aim.targets.getFirst();
        com.razlom.boon.BoonEvents.fire(p, com.razlom.boon.BoonEvent.SPECIAL, target, point);
    }

    public float guarded(ServerPlayer player, Vec3 from, LivingEntity attacker, float damage) {
        long now = run.level().getGameTime();
        if (now >= guardUntil || from == null || damage <= 0) return damage;
        Vec3 direction = from.subtract(player.position()).multiply(1, 0, 1).normalize();
        if (direction.dot(Vec3.directionFromRotation(0, player.getYRot())) < .3) return damage;
        run.level().playSound(null, player.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, .8f, 1.05f);
        counterUntil = now + 30;
        if (run.equipment().legend() == LegendaryWeapon.WATCHBLADE) watchbladeArmed = true;
        com.razlom.boon.BoonEvents.fire(player, com.razlom.boon.BoonEvent.GUARD, attacker, player.position());
        return damage * .25f;
    }

    private Aim aim(ServerPlayer p, double distance, double width) {
        Vec3 start = p.getEyePosition();
        Vec3 cast = start.add(p.getLookAngle().scale(distance));
        var level = run.level();
        var clip = level.clip(new ClipContext(start, cast, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 end = clip.getLocation();
        var targets = level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(1),
                        enemy -> ownedEnemy(enemy) && enemy.getBoundingBox().inflate(width).clip(start, end).isPresent())
                .stream().sorted(Comparator.comparingDouble(p::distanceToSqr)).toList();
        return new Aim(targets.isEmpty() ? end : targets.getFirst().position().add(0, .65, 0), end, targets);
    }

    private Vec3 spellPoint(ServerPlayer player, Vec3 end) {
        Vec3 from = player.position();
        Vec3 horizontal = end.subtract(from).multiply(1, 0, 1);
        Vec3 direction = horizontal.normalize();
        for (double distance = horizontal.length(); distance > 1; distance--) {
            Vec3 point = from.add(direction.scale(distance));
            point = new Vec3(point.x, run.arenaCenter().y, point.z);
            BlockPos feet = BlockPos.containing(point);
            if (run.allowSupportAt(point) && run.level().getBlockState(feet).getCollisionShape(run.level(), feet).isEmpty()
                    && run.level().getBlockState(feet.below()).isFaceSturdy(run.level(), feet.below(), Direction.UP)) {
                return point.add(0, .65, 0);
            }
        }
        return from.add(0, .65, 0);
    }

    private void trail(ServerPlayer p, Vec3 to, boolean magic) {
        Vec3 start = p.getEyePosition(), delta = to.subtract(start);
        int steps = Math.min(30, (int) Math.ceil(delta.length()));
        var level = run.level();
        for (int i = 1; i <= steps; ++i) {
            Vec3 point = start.add(delta.scale(i / (double) steps));
            level.sendParticles(magic ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.CRIT,
                    point.x, point.y, point.z, 1, 0, 0, 0, .01);
        }
        level.playSound(null, p.blockPosition(), magic ? SoundEvents.BLAZE_SHOOT : SoundEvents.ARROW_SHOOT,
                SoundSource.PLAYERS, .65f, 1.0f);
    }

    private boolean strikeArea(ServerPlayer p, AttackShape shape, float damage, Damage.Kind kind, boolean pierce, int slowTicks) {
        run.hazards().onStrike(p, shape);
        LivingEntity first = null;
        for (var enemy : CombatState.enemiesIn(run.level(), shape, p.position())) {
            if (RunManager.get(p) != run) break;
            if (!ownedEnemy(enemy) || !clearLine(p, enemy)) continue;
            if (!hit(p, enemy, damage, kind, pierce)) continue;
            if (slowTicks > 0 && enemy.isAlive()) {
                enemy.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, slowTicks));
            }
            if (first == null) first = enemy;
        }
        if (first != null && kind != Damage.Kind.SPECIAL) fireStrike(p, first);
        return first != null;
    }

    void thunderAnvil(ServerPlayer player) {
        if (RunManager.get(player) != run) return;
        nearby(player.position(), 5).stream().filter(enemy -> clearLine(player, enemy))
                .min(Comparator.comparingDouble(player::distanceToSqr))
                .ifPresent(enemy -> Damage.lightning(player, enemy, 4, false));
    }

    private boolean clearLine(net.minecraft.world.entity.Entity from, LivingEntity to) {
        return run.level().clip(new ClipContext(from.getEyePosition(), to.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private boolean hit(ServerPlayer p, LivingEntity e, float amount, Damage.Kind kind, boolean pierce) {
        return Damage.playerHits(p, e, amount, kind, p.position(), true, pierce, .5, 2, pierce) > 0;
    }

    private static void fireStrike(ServerPlayer p, LivingEntity target) {
        com.razlom.boon.BoonEvents.fire(p, com.razlom.boon.BoonEvent.STRIKE, target, p.position());
    }

    public void poison(LivingEntity target, float damage) {
        if (ownedEnemy(target)) toxins.merge(target, new Toxin(run.level().getGameTime() + 80, damage),
                (previous, next) -> new Toxin(next.expires, Math.max(previous.damage, next.damage)));
    }

    public void field(Vec3 position, float strength) {
        field(position, strength, 4.5);
    }

    public void field(Vec3 position, float strength, double radius) {
        Vec3 point = new Vec3(position.x, run.arenaCenter().y, position.z);
        if (fields.size() < 4 && run.allowSupportAt(point)) {
            fields.add(new Field(point, run.level().getGameTime() + 55, strength, radius));
        }
    }

    public void portal(ServerPlayer player, Vec3 pos, float strength) {
        Vec3 point = new Vec3(pos.x, run.arenaCenter().y, pos.z);
        if (!run.allowSupportAt(point)) return;
        run.fx(Messages.Fx.at(Messages.FX_TELEPORT, point.x, point.y, point.z, 2f));
        run.hazards().onStrike(player, new AttackShape.Circle(point.x, point.y, point.z, 2));
        for (var target : nearby(point, 3.3)) {
            if (target instanceof com.razlom.entity.SlagGrabber || target instanceof com.razlom.entity.NameKeeper) continue;
            var attribute = target.getAttribute(Attributes.SCALE);
            if (attribute != null) {
                attribute.addOrUpdateTransientModifier(new AttributeModifier(WARP, -.27, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                warps.put(target, run.level().getGameTime() + 70);
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 70, 1));
            }
            Vec3 direction = player.position().subtract(point).multiply(1, 0, 1).normalize();
            Vec3 exit = point.add(direction.scale(2.5));
            BlockPos floor = BlockPos.containing(exit).below();
            if (run.allowSupportAt(exit) && run.level().getBlockState(floor).isFaceSturdy(run.level(), floor, Direction.UP)
                    && run.level().noCollision(target, target.getBoundingBox().move(exit.subtract(target.position())))
                    && run.level().getEntities(target, target.getBoundingBox().move(exit.subtract(target.position())),
                    entity -> entity instanceof LivingEntity && entity.isAlive()).isEmpty()) {
                target.teleportTo(exit.x, exit.y, exit.z);
                run.fx(Messages.Fx.at(Messages.FX_TELEPORT, exit.x, exit.y, exit.z, 1.4f));
            }
            Damage.playerHits(player, target, 2 * strength, Damage.Kind.OTHER, point, false, true, 0, 0);
        }
    }

    public void summon(ServerPlayer player, Vec3 center) {
        if (allies.size() >= 3 || !run.waves().encounterActive()) return;
        EntityType<? extends Mob> type = ALLIES.get(nextAlly % ALLIES.size());
        var mob = type.create(run.level());
        if (mob == null) return;
        var origin = BlockPos.containing(center.x, run.arenaCenter().y, center.z);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            var block = origin.relative(direction, 2);
            Vec3 point = Vec3.atBottomCenterOf(block);
            if (!run.allowSupportAt(point) || !run.level().getBlockState(block.below())
                    .isFaceSturdy(run.level(), block.below(), Direction.UP)) continue;
            mob.moveTo(point.x, point.y, point.z, player.getYRot(), 0);
            if (!run.level().noCollision(mob, mob.getBoundingBox()) || mob.distanceToSqr(player) < 2.25) continue;
            if (type == EntityType.SKELETON) mob.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
            mob.setNoAi(true);
            mob.setInvulnerable(true);
            mob.setPersistenceRequired();
            mob.getPersistentData().putLong("RazlomRun", run.id());
            mob.setCustomName(net.minecraft.network.chat.Component.translatable("razlom.class.ally", mob.getType().getDescription()));
            if (run.level().addFreshEntity(mob)) {
                allies.add(new Ally(mob, run.level().getGameTime() + 160));
                nextAlly++;
                run.fx(Messages.Fx.at(Messages.FX_SPAWN, point.x, point.y, point.z, 12));
            }
            return;
        }
    }

    void tick(ServerPlayer player, long now) {
        if (run.phase() != Run.Phase.ARENA) { clear(); return; }
        allies.removeIf(ally -> {
            if (now < ally.expires && ally.mob.isAlive()) return false;
            ally.mob.discard();
            return true;
        });
        // Попадания могут вызвать новый призыв через событие дара. Он начнёт действовать на следующем тике.
        var activeAllies = List.copyOf(allies);
        warps.entrySet().removeIf(entry -> {
            if (now < entry.getValue() && entry.getKey().isAlive()) return false;
            restoreShape(entry.getKey());
            return true;
        });
        toxins.entrySet().removeIf(entry -> !entry.getKey().isAlive() || now >= entry.getValue().expires);
        if (now % 20 == 0) for (var entry : List.copyOf(toxins.entrySet())) {
            var enemy = entry.getKey();
            Damage.burn(player, enemy, entry.getValue().damage);
            if (RunManager.get(player) != run) return;
            run.level().sendParticles(ParticleTypes.ITEM_SLIME, enemy.getX(), enemy.getY() + .65, enemy.getZ(), 5, .2, .24, .2, .015);
        }
        fields.removeIf(field -> now >= field.expires);
        if (now % 5 == 0) for (var field : List.copyOf(fields)) {
            var point = field.pos;
            run.level().sendParticles(ParticleTypes.REVERSE_PORTAL, point.x, point.y + .47, point.z, 22, field.radius / 3, .4, field.radius / 3, .025);
            for (var target : nearby(point, field.radius)) {
                if (!(target instanceof com.razlom.entity.SlagGrabber || target instanceof com.razlom.entity.NameKeeper)) {
                    Vec3 pull = point.subtract(target.position()).multiply(1, 0, 1);
                    target.setDeltaMovement(target.getDeltaMovement().scale(.5).add(pull.normalize().scale(.45 * field.strength)));
                    target.hurtMarked = true;
                }
                if (now % 10 == 0) {
                    Damage.playerHits(player, target, 1.4f * field.strength, Damage.Kind.OTHER, point, false, true, 0, 0);
                    if (RunManager.get(player) != run) return;
                }
            }
        }
        if (now % 4 != 0) return;
        for (Ally ally : activeAllies) {
            Mob mob = ally.mob;
            if (!mob.isAlive()) continue;
            LivingEntity target = nearby(mob.position(), 12).stream()
                    .filter(enemy -> clearLine(mob, enemy)).min(Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
            if (target == null) continue;
            Vec3 step = target.position().subtract(mob.position()).multiply(1, 0, 1);
            boolean skeleton = mob.getType() == EntityType.SKELETON;
            double reach = skeleton ? 10 : 2.2;
            if (step.lengthSqr() > reach * reach) {
                var movement = step.normalize().scale(.39);
                Vec3 end = mob.position().add(movement);
                var floor = BlockPos.containing(end).below();
                if (run.allowSupportAt(end) && run.level().getBlockState(floor)
                        .isFaceSturdy(run.level(), floor, Direction.UP)) {
                    mob.setYRot((float) Math.toDegrees(Math.atan2(-movement.x, movement.z)));
                    mob.yBodyRot = mob.getYRot();
                    mob.move(net.minecraft.world.entity.MoverType.SELF, movement);
                }
            } else if (now % 20 == 0) {
                if (mob.getType() == EntityType.IRON_GOLEM) {
                    run.level().broadcastEntityEvent(mob, (byte) 4);
                } else if (skeleton) {
                    Vec3 from = mob.getEyePosition();
                    Vec3 to = target.getBoundingBox().getCenter();
                    for (int i = 1; i <= 6; i++) {
                        Vec3 point = from.lerp(to, i / 6.0);
                        run.level().sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 1, 0, 0, 0, 0);
                    }
                    run.level().playSound(null, mob.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, .65f, 1.05f);
                } else {
                    mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                }
                float damage = Damage.playerHits(player, target, mob.getType() == EntityType.IRON_GOLEM ? 5 : 3,
                        Damage.Kind.OTHER, mob.position(), false, true, .35, 1);
                if (RunManager.get(player) != run) return;
                if (damage > 0) com.razlom.boon.BoonEvents.fire(player, com.razlom.boon.BoonEvent.ALLY_HIT, target, target.position());
                if (RunManager.get(player) != run) return;
            }
        }
    }

    private boolean ownedEnemy(LivingEntity entity) {
        return entity instanceof RiftEnemy enemy && enemy.core().runId == run.id() && entity.isAlive();
    }

    private List<LivingEntity> nearby(Vec3 pos, double radius) {
        return run.level().getEntitiesOfClass(LivingEntity.class, new AABB(pos, pos).inflate(radius, 2, radius),
                enemy -> ownedEnemy(enemy) && enemy.position().multiply(1, 0, 1)
                        .distanceToSqr(pos.multiply(1, 0, 1)) <= radius * radius);
    }

    private static void restoreShape(LivingEntity target) {
        var attribute = target.getAttribute(Attributes.SCALE);
        if (attribute != null) attribute.removeModifier(WARP);
    }

    public void clear() {
        for (Ally ally : allies) ally.mob.discard();
        allies.clear();
        fields.clear();
        toxins.clear();
        warps.keySet().forEach(ClassAbilities::restoreShape);
        warps.clear();
        var player = run.player();
        if (guardUntil > run.level().getGameTime() && player != null) {
            run.fx(Messages.Fx.at(Messages.FX_GUARD_POSE, player.getId(), 0, 0, 0));
        }
        guardUntil = counterUntil = 0;
        watchbladeArmed = false;
    }
}
