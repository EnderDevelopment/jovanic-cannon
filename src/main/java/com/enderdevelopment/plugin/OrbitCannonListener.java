package com.enderdevelopment.plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.SmallFireball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * Fishing-rod controlled orbit strike cannon.
 * Left-click a fishing rod to arm/disarm, right-click to launch a volley of
 * orbiting orbs that strike nearby enemies. No gamemode checks are made, so
 * it works in survival, creative and adventure alike.
 */
public final class OrbitCannonListener implements Listener {

    private static final int ORB_COUNT = 6;
    private static final int ORB_LIFETIME_TICKS = 120;
    private static final double MIN_RADIUS = 1.6;
    private static final double MAX_RADIUS = 4.0;
    private static final double GROW_RATE = 0.02;
    private static final double ORBIT_SPEED = 0.25;
    private static final double HIT_RANGE = 2.2;
    private static final double DAMAGE = 6.0;
    private static final long COOLDOWN_MS = 1500;

    private final Main plugin;
    private final Set<UUID> armed = new HashSet<>();
    private final Set<UUID> runningVolleys = new HashSet<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final List<VolleyTask> tasks = new ArrayList<>();

    public OrbitCannonListener(Main plugin) {
        this.plugin = plugin;
    }

    public boolean toggle(Player player) {
        UUID id = player.getUniqueId();
        if (this.armed.contains(id)) {
            this.armed.remove(id);
            return false;
        }
        this.armed.add(id);
        return true;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.FISHING_ROD) {
            return;
        }
        Action action = event.getAction();
        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            event.setCancelled(true);
            boolean on = toggle(event.getPlayer());
            event.getPlayer().sendMessage(Component.text(
                    "Orbit Strike Cannon " + (on ? "armed" : "disarmed") + ".")
                    .color(on ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
            return;
        }
        if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            event.setCancelled(true);
            Player player = event.getPlayer();
            if (!this.armed.contains(player.getUniqueId())) {
                return;
            }
            if (this.runningVolleys.contains(player.getUniqueId())) {
                return;
            }
            long now = System.currentTimeMillis();
            Long last = this.cooldowns.get(player.getUniqueId());
            if (last != null && now - last < COOLDOWN_MS) {
                return;
            }
            this.cooldowns.put(player.getUniqueId(), now);
            fireVolley(player);
        }
    }

    private void fireVolley(Player player) {
        Location center = player.getLocation().add(0, 1.2, 0);
        List<Orb> orbs = new ArrayList<>();
        for (int i = 0; i < ORB_COUNT; i++) {
            double offset = (Math.PI * 2.0 * i) / ORB_COUNT;
            SmallFireball ball = player.getWorld().spawn(center, SmallFireball.class, fb -> {
                fb.setShooter(player);
                fb.setIsIncendiary(false);
                fb.setYield(0.0f);
            });
            orbs.add(new Orb(ball, offset));
        }
        player.getWorld().playSound(center, Sound.ENTITY_BLAZE_SHOOT, 1.0f, 1.5f);
        this.runningVolleys.add(player.getUniqueId());
        VolleyTask task = new VolleyTask(this, player.getUniqueId(), orbs);
        this.tasks.add(task);
        task.runTaskTimer(this.plugin, 1L, 1L);
    }

    private void orbTrail(Location pos) {
        pos.getWorld().spawnParticle(Particle.FLAME, pos, 2, 0.05, 0.05, 0.05, 0.0);
    }

    private void orbPoof(Location pos) {
        pos.getWorld().spawnParticle(Particle.POOF, pos, 6, 0.1, 0.1, 0.1, 0.02);
    }

    private void strike(Location pos, LivingEntity target, Player owner) {
        target.damage(DAMAGE, owner);
        pos.getWorld().spawnParticle(Particle.EXPLOSION, pos, 1, 0, 0, 0, 0);
        pos.getWorld().playSound(pos, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.6f);
    }

    public void clearAll() {
        for (VolleyTask task : this.tasks) {
            task.hardStop();
        }
        this.tasks.clear();
        this.runningVolleys.clear();
    }

    /** One orbiting strike orb. */
    static final class Orb {
        final SmallFireball ball;
        final double angleOffset;
        int age;
        boolean done;

        Orb(SmallFireball ball, double angleOffset) {
            this.ball = ball;
            this.angleOffset = angleOffset;
        }
    }

    /** Moves the orbs of one volley around the owner and strikes enemies. */
    static final class VolleyTask extends BukkitRunnable {

        private final OrbitCannonListener listener;
        private final UUID ownerId;
        private final List<Orb> orbs;
        private boolean finished;

        VolleyTask(OrbitCannonListener listener, UUID ownerId, List<Orb> orbs) {
            this.listener = listener;
            this.ownerId = ownerId;
            this.orbs = orbs;
        }

        @Override
        public void run() {
            if (this.finished) {
                return;
            }
            Player owner = Bukkit.getPlayer(this.ownerId);
            if (owner == null || !owner.isOnline() || owner.isDead()) {
                hardStop();
                return;
            }
            Location center = owner.getLocation().add(0, 1.2, 0);
            boolean anyAlive = false;
            for (Orb orb : this.orbs) {
                if (orb.done || !orb.ball.isValid()) {
                    continue;
                }
                anyAlive = true;
                orb.age++;
                if (orb.age > ORB_LIFETIME_TICKS) {
                    expire(orb);
                    continue;
                }
                double radius = Math.min(MAX_RADIUS, MIN_RADIUS + orb.age * GROW_RATE);
                double angle = orb.angleOffset + orb.age * ORBIT_SPEED;
                double x = center.getX() + Math.cos(angle) * radius;
                double y = center.getY() + Math.sin(orb.age * 0.18) * 0.5;
                double z = center.getZ() + Math.sin(angle) * radius;
                Location pos = new Location(center.getWorld(), x, y, z);
                orb.ball.teleport(pos);
                orb.ball.setVelocity(new Vector(0, 0.01, 0));
                this.listener.orbTrail(pos);
                strikeNear(orb, owner, pos);
            }
            if (!anyAlive) {
                hardStop();
            }
        }

        private void strikeNear(Orb orb, Player owner, Location pos) {
            LivingEntity best = null;
            double bestDist = HIT_RANGE;
            for (Entity e : pos.getWorld().getNearbyEntities(pos, HIT_RANGE, HIT_RANGE, HIT_RANGE)) {
                if (!(e instanceof LivingEntity living)) {
                    continue;
                }
                if (living.getUniqueId().equals(owner.getUniqueId())
                        || living instanceof ArmorStand || living.isDead()) {
                    continue;
                }
                double dist = living.getLocation().distance(pos);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = living;
                }
            }
            if (best != null) {
                this.listener.strike(pos, best, owner);
                expire(orb);
            }
        }

        private void expire(Orb orb) {
            orb.done = true;
            this.listener.orbPoof(orb.ball.getLocation());
            orb.ball.remove();
        }

        /** Cancels the task and despawns every remaining orb. */
        void hardStop() {
            if (this.finished) {
                return;
            }
            this.finished = true;
            cancel();
            for (Orb orb : this.orbs) {
                if (orb.ball != null && orb.ball.isValid()) {
                    orb.ball.remove();
                }
            }
            this.listener.tasks.remove(this);
            this.listener.runningVolleys.remove(this.ownerId);
        }
    }
}
