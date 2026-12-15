package arcane.paper;

import java.util.*;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

final class Books {
    static final String NAMESPACE = "arcanebooks";
    private final Map<String, Enchantment> registry = new TreeMap<>();
    private final Map<String, List<Enchantment>> abilities = new HashMap<>();

    Books() {
        for (Enchantment enchantment : Registry.ENCHANTMENT) {
            NamespacedKey key = enchantment.getKey();
            if (key.getNamespace().equals(NAMESPACE) && !CustomBooks.retired().contains(key.getKey())) {
                registry.put(key.getKey(), enchantment);
                abilities.computeIfAbsent(CustomBooks.templateFor(key.getKey()), ignored -> new ArrayList<>()).add(enchantment);
            }
        }
    }

    NavigableSet<String> ids() { return new TreeSet<>(registry.keySet()); }
    Enchantment find(String id) { return registry.get(id); }
    int size() { return registry.size(); }

    int level(ItemStack item, String ability) {
        if (item == null || item.getType().isAir()) return 0;
        int level = 0;
        for (var ench : abilities.getOrDefault(ability, List.of())) {
            level = Math.max(level, Math.min(ench.getMaxLevel(), item.getEnchantmentLevel(ench)));
        }
        return level;
    }

    int consume(ItemStack item, String ability) {
        if (item == null) return -1;
        Enchantment selected = null;
        int best = 0;
        for (var ench : abilities.getOrDefault(ability, List.of())) {
            int current = Math.min(ench.getMaxLevel(), item.getEnchantmentLevel(ench));
            if (current > best) { best = current; selected = ench; }
        }
        if (selected == null) return -1;
        if (best == 1) item.removeEnchantment(selected);
        else item.addUnsafeEnchantment(selected, best - 1);
        return best - 1;
    }
}
