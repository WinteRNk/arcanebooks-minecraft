package arcane.paper;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.util.Vector;

final class Equipment implements Listener {
    private static final NamespacedKey REACH = new NamespacedKey("arcanebooks", "alcance_activo");
    private final ArcaneBooks plugin;
    private final Books books;
    private final Map<UUID, Integer> reach = new HashMap<>();
    private final Map<UUID, Grapple> hooks = new HashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private final Map<UUID, Glide> glides = new HashMap<>();
    private long clock;

    Equipment(ArcaneBooks plugin, Books books) { this.plugin = plugin; this.books = books; }

    void tick() {
        clock++;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR) { clear(player); continue; }
            UUID id = player.getUniqueId();
            if (hooks.containsKey(id)) pull(player, hooks.get(id));
            if (player.isGliding()) glide(player);
            else glides.remove(id);
            grip(player);
            if (clock % 4 == 0) {
                adjustReach(player);
                attract(player);
            }
        }
    }

    private void adjustReach(Player player) {
        int level = books.level(player.getInventory().getChestplate(), "alcance");
        UUID id = player.getUniqueId();
        if (level == reach.getOrDefault(id, 0)) return;
        var attribute = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        if (attribute == null) return;
        attribute.removeModifier(REACH);
        if (level > 0) {
            attribute.addTransientModifier(new AttributeModifier(REACH, level, AttributeModifier.Operation.ADD_NUMBER));
            reach.put(id, level);
        } else reach.remove(id);
    }

    private void attract(Player player) {
        int level = books.level(player.getInventory().getLeggings(), "atraccion");
        if (level == 0) return;
        double radius = 1.5 + 1.5 * level;
        Location center = player.getLocation().add(0, .55, 0);
        for (Item item : player.getWorld().getNearbyEntitiesByType(Item.class, center, radius)) {
            if (!item.canPlayerPickup() || item.getPickupDelay() > 0 ||
                item.getOwner() != null && !item.getOwner().equals(player.getUniqueId())) continue;
            Vector delta = center.toVector().subtract(item.getLocation().toVector());
            double gap = delta.length();
            if (gap < .55 || gap > radius) continue;
            if (player.getWorld().rayTraceBlocks(item.getLocation(), delta, gap, FluidCollisionMode.NEVER, true) != null) continue;
            item.setVelocity(delta.multiply(Math.min(.75, gap * .35) / gap));
        }
    }

    private void grip(Player player) {
        if (!player.isOnGround() || player.isGliding()) return;
        int level = books.level(player.getInventory().getBoots(), "agarre");
        if (level == 0 || !Tag.ICE.isTagged(player.getLocation().subtract(0, .2, 0).getBlock().getType())) return;
        Input input = player.getCurrentInput();
        if (input.isForward() != input.isBackward() || input.isLeft() != input.isRight()) return;
        Vector velocity = player.getVelocity();
        if (velocity.getX() * velocity.getX() + velocity.getZ() * velocity.getZ() < 1e-6) return;
        double factor = .60 / .98;
        player.setVelocity(new Vector(velocity.getX() * factor, velocity.getY(), velocity.getZ() * factor));
    }

    private void glide(Player player) {
        UUID id = player.getUniqueId();
        var chest = player.getInventory().getChestplate();
        int level = chest != null && chest.getType() == Material.ELYTRA ? books.level(chest, "vuelo_rasante") : 0;
        if (level == 0) { glides.remove(id); return; }

        var state = glides.computeIfAbsent(id, ignored -> new Glide());
        if (++state.ticks < 12 || clock % 3 != 0) return;
        Vector velocity = player.getVelocity();
        double radius = 2 + 2 * level;
        Location start = player.getLocation();
        var hit = player.getWorld().rayTraceBlocks(start, new Vector(0, -1, 0), radius, FluidCollisionMode.ALWAYS, true);
        double target = 0;
        if (hit != null && hit.getHitBlock() != null && !hit.getHitBlock().isLiquid()
            && hit.getHitBlockFace() == org.bukkit.block.BlockFace.UP) {
            double distance = start.getY() - hit.getHitPosition().getY();
            double strength = switch (level) { case 1 -> .15; case 2 -> .25; default -> .35; };
            target = strength * Math.clamp((radius - distance) / 2, 0, 1);
        }
        // Calcula la velocidad base a partir de la bonificación anterior. El planeo y
        // los cohetes pueden añadir velocidad, pero el encanto no debe acumularse cada tick.
        double x = velocity.getX(), z = velocity.getZ();
        if (state.factor > 1 && state.applied != null && state.applied.lengthSquared() > .01) {
            Vector horizontal = new Vector(x, 0, z);
            if (horizontal.lengthSquared() > .01) {
                Vector previousBonus = state.applied.clone().multiply(1 - 1 / state.factor);
                double alignment = Math.max(0, horizontal.dot(previousBonus)
                        / (horizontal.length() * previousBonus.length()));
                Vector base = horizontal.subtract(previousBonus.multiply(alignment));
                x = base.getX();
                z = base.getZ();
            }
        }
        state.strength += (target - state.strength) * .5;
        double speed = Math.hypot(x, z);
        double output = speed < .14 || speed >= 2.4 ? speed : Math.min(2.4, speed * (1 + state.strength));
        state.factor = speed > .001 ? output / speed : 1;
        var direction = new Vector(x, 0, z);
        if (speed >= .14) {
            var look = player.getEyeLocation().getDirection().setY(0);
            if (look.lengthSquared() > .04) {
                direction.normalize().multiply(.78).add(look.normalize().multiply(.22 * state.strength));
                direction.normalize().multiply(speed);
            }
        }
        state.applied = direction.multiply(state.factor);
        if (Math.abs(state.applied.getX() - velocity.getX()) + Math.abs(state.applied.getZ() - velocity.getZ()) > .012) {
            player.setVelocity(new Vector(state.applied.getX(), velocity.getY(), state.applied.getZ()));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void exhaust(EntityExhaustionEvent event) {
        if (event.getEntity() instanceof Player player && event.getExhaustionReason() == EntityExhaustionEvent.ExhaustionReason.SPRINT) {
            int level = books.level(player.getInventory().getBoots(), "caminante");
            if (level > 0) event.setExhaustion(event.getExhaustion() * (1 - .08f * level));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void flame(EntityCombustEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        int level = 0;
        for (var item : player.getInventory().getArmorContents()) level = Math.max(level, books.level(item, "brasa"));
        if (level > 0) event.setDuration(event.getDuration() * (1 - .12f * level));
    }

    @EventHandler(ignoreCancelled = true)
    public void air(EntityAirChangeEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.getAmount() <= player.getRemainingAir()) return;
        int level = books.level(player.getInventory().getHelmet(), "destilacion");
        if (level > 0) event.setAmount(Math.min(player.getMaximumAir(), event.getAmount() + 3 * level));
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void hit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow) || !(arrow.getShooter() instanceof Player player)
            || event.getHitBlock() == null || event.getHitBlockFace() == null || !arrow.isShotFromCrossbow()) return;
        int level = books.level(arrow.getWeapon(), "garfio");
        if (level == 0 || player.isSneaking() || player.isGliding() || player.isInsideVehicle() || player.isDead()
            || player.getWorld() != arrow.getWorld() || clock < cooldown.getOrDefault(player.getUniqueId(), 0L)
            || hooks.containsKey(player.getUniqueId())) return;
        var block = event.getHitBlock();
        if (!block.getType().isSolid()) return;
        Location anchor = arrow.getLocation();
        double range = 6 + 6 * level;
        if (player.getEyeLocation().distanceSquared(anchor) > range * range) return;
        var face = event.getHitBlockFace();
        boolean ledge = face.getModY() == 0 && anchor.getY() - block.getY() >= .57
            && block.getRelative(0, 1, 0).isEmpty() && block.getRelative(0, 2, 0).isEmpty();
        var destination = anchor.clone().add(face.getDirection().multiply(1.05)).add(0, ledge ? .1 : -.85, 0);
        hooks.put(player.getUniqueId(), new Grapple(block.getLocation(), anchor, destination, ledge, clock + 55));
        arrow.remove();
        block.getWorld().playSound(anchor, Sound.BLOCK_CHAIN_PLACE, .8f, 1.15f);
    }

    private void pull(Player player, Grapple grapple) {
        if (clock > grapple.until() || player.getWorld() != grapple.block().getWorld() || player.isGliding()
            || player.isSneaking() || player.isInsideVehicle() || !grapple.block().isChunkLoaded()
            || !grapple.block().getBlock().getType().isSolid()) {
            release(player);
            return;
        }
        Vector delta = grapple.destination().toVector().subtract(player.getLocation().toVector());
        double distance = delta.length();
        if (distance < .7) {
            player.setVelocity(grapple.ledge() ? new Vector(0, .52, 0) : player.getVelocity().multiply(.15));
            release(player);
            return;
        }
        Vector step = delta.multiply(Math.min(1.12, .29 + distance * .18) / distance);
        var ray = player.getWorld().rayTraceBlocks(player.getLocation().add(0, 1, 0), step, step.length(), FluidCollisionMode.NEVER, true);
        if (ray != null) { release(player); return; }
        player.setVelocity(step);
        if (clock % 3 == 0) {
            Location eye = player.getEyeLocation();
            Vector line = grapple.anchor().toVector().subtract(eye.toVector());
            int dots = Math.clamp((int)line.length(), 3, 18);
            for (int n = 1; n <= dots; n++) player.getWorld().spawnParticle(Particle.CRIT,
                eye.clone().add(line.clone().multiply(n / (double)dots)), 1, 0, 0, 0, 0);
        }
    }

    private void release(Player player) {
        UUID id = player.getUniqueId();
        hooks.remove(id);
        cooldown.put(id, clock + 40);
    }

    @EventHandler public void quit(PlayerQuitEvent event) { clear(event.getPlayer()); }

    private void clear(Player player) {
        UUID id = player.getUniqueId();
        hooks.remove(id);
        cooldown.remove(id);
        glides.remove(id);
        if (reach.remove(id) != null) {
            var attribute = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
            if (attribute != null) attribute.removeModifier(REACH);
        }
    }

    void close() { for (Player player : plugin.getServer().getOnlinePlayers()) clear(player); }

    private record Grapple(Location block, Location anchor, Location destination, boolean ledge, long until) {}
    private static final class Glide { int ticks; double strength; double factor = 1; Vector applied; }
}
