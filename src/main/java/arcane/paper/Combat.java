package arcane.paper;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.inventory.ItemStack;

final class Combat implements Listener {
    private final ArcaneBooks plugin;
    private final Books books;
    private final Map<UUID, Long> bleeding = new HashMap<>();
    private final Map<UUID, ChargedHit> chargedHits = new HashMap<>();
    private int attackTick;

    private record ChargedHit(UUID target, int level) {}
    private final Map<Monster, Set<UUID>> ambushed = new WeakHashMap<>();

    Combat(ArcaneBooks plugin, Books books) { this.plugin = plugin; this.books = books; }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void damage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity victim) || event.getFinalDamage() <= 0) return;
        if (victim instanceof Monster mob && event.getDamager() instanceof AbstractArrow arrow && arrow.getShooter() instanceof Player shooter) {
            ItemStack weapon = arrow.getWeapon();
            if (weapon == null || weapon.getType() != Material.BOW || shooter.equals(mob.getTarget())) return;
            int level = books.level(weapon, "acecho");
            if (level > 0 && ambushed.computeIfAbsent(mob, ignored -> new HashSet<>()).add(shooter.getUniqueId()))
                event.setDamage(event.getDamage() + .75 * level);
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void captureCharge(PrePlayerAttackEntityEvent event) {
        int tick = Bukkit.getCurrentTick();
        if (attackTick != tick) {
            chargedHits.clear();
            attackTick = tick;
        }
        Player player = event.getPlayer();
        UUID attacker = player.getUniqueId();
        chargedHits.remove(attacker);
        if (!event.willAttack() || player.getAttackCooldown() < .95f || !(event.getAttacked() instanceof LivingEntity victim)) return;
        if (victim instanceof Player && !victim.getWorld().getPVP()) return;

        long now = player.getWorld().getGameTime();
        if (bleeding.getOrDefault(attacker, -1L) > now) return;
        int level = books.level(player.getInventory().getItemInMainHand(), "hemorragia");
        if (level > 0) chargedHits.put(attacker, new ChargedHit(victim.getUniqueId(), level));
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void applyBleeding(EntityDamageByEntityEvent event) {
        if (attackTick != Bukkit.getCurrentTick() || event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || !(event.getDamager() instanceof Player player) || !(event.getEntity() instanceof LivingEntity victim)) return;

        UUID attacker = player.getUniqueId();
        ChargedHit hit = chargedHits.get(attacker);
        if (hit == null || !hit.target().equals(victim.getUniqueId())) return;
        chargedHits.remove(attacker);
        if (event.getFinalDamage() <= 0 || (victim instanceof Player && !victim.getWorld().getPVP())) return;

        long now = player.getWorld().getGameTime();
        bleeding.values().removeIf(expiry -> expiry <= now);
        bleeding.put(attacker, now + 90);
        for (int pulse = 1; pulse <= 3; pulse++) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && victim.isValid() && !victim.isDead() && player.getWorld() == victim.getWorld()
                        && (!(victim instanceof Player) || victim.getWorld().getPVP())) {
                    victim.damage(.5 * hit.level(), player);
                    victim.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, victim.getLocation().add(0, 1, 0), 2, .2, .2, .2, 0);
                }
            }, pulse * 21L);
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void fatal(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.getFinalDamage() < player.getHealth()
            || event.getCause() == EntityDamageEvent.DamageCause.KILL || event.getCause() == EntityDamageEvent.DamageCause.VOID) return;
        var inventory = player.getInventory();
        if (inventory.getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING
            || inventory.getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING) return;
        var chest = inventory.getChestplate();
        int remaining = books.consume(chest, "ultimo_aliento");
        if (remaining < 0) return;
        inventory.setChestplate(chest);
        var health = player.getAttribute(Attribute.MAX_HEALTH);
        double maximum = health == null ? 20 : health.getValue();
        // Conserva un golpe real pequeño para que Minecraft complete los efectos de la maza.
        double retainedDamage = 0;
        if (event instanceof EntityDamageByEntityEvent hit && hit.getDamager() instanceof Player attacker
                && attacker.getInventory().getItemInMainHand().getEnchantmentLevel(org.bukkit.enchantments.Enchantment.WIND_BURST) > 0) {
            event.setDamage(Math.min(event.getDamage(), Math.min(1, maximum / 4)));
            retainedDamage = event.getFinalDamage();
        } else event.setCancelled(true);
        player.setHealth(Math.min(maximum, 6 + retainedDamage));
        player.sendActionBar(Component.text(remaining == 0 ? "Último Aliento se agotó" : "Último Aliento · " + remaining + " cargas", NamedTextColor.GOLD));
        player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0, 1, 0), 24, .35, .55, .35, .15);
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, .7f, 1.15f);
    }
}
