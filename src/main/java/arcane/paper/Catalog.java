package arcane.paper;

import java.util.*;
import io.papermc.paper.command.brigadier.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;


final class Catalog implements BasicCommand, Listener {
    private static final String VIEW = "arcanebooks.view", DEMO = "arcanebooks.demo";
    private static final Map<String, String> DETAILS = Map.ofEntries(
        Map.entry("veta_viva", "Pico · Mina minerales conectados."),
        Map.entry("tala", "Hacha · Tala por etapas. El nivel III puede replantar."),
        Map.entry("atraccion", "Pantalones · Atrae objetos cercanos."),
        Map.entry("conservacion", "Herramientas · Ahorra desgaste ocasionalmente."),
        Map.entry("excavacion", "Pala · Excava bloques vecinos. El nivel II no tiene recarga."),
        Map.entry("corte_limpio", "Hacha · Recoge troncos sin corteza."),
        Map.entry("siembra", "Azada · Replanta cultivos maduros usando semillas."),
        Map.entry("cosecha", "Azada · Recoge cultivos maduros cercanos."),
        Map.entry("caminante", "Botas · Reduce el agotamiento al correr."),
        Map.entry("brasa", "Armadura · Reduce el tiempo que ardes."),
        Map.entry("agarre", "Botas · Reduce el deslizamiento sobre hielo."),
        Map.entry("hemorragia", "Hacha · Golpes cargados causan daño leve periódico a monstruos."),
        Map.entry("acecho", "Arco · Potencia el primer disparo a un monstruo desprevenido."),
        Map.entry("ultimo_aliento", "Pechera · Consume un nivel para salvarte con 3 corazones."),
        Map.entry("vuelo_rasante", "Elytra · Gana velocidad horizontal cerca del suelo."),
        Map.entry("alcance", "Pechera · Añade un bloque de alcance de construcción por nivel."),
        Map.entry("garfio", "Ballesta · Engánchate a una pared. Agáchate para soltar el cable."),
        Map.entry("poda", "Tijeras · Agáchate y poda plantas desde la punta. Conserva la base."),
        Map.entry("cizalla", "Tijeras · Agáchate y rompe hojas para cortarlas en cadena."),
        Map.entry("destilacion", "Casco · Recupera aire más rápido al salir del agua."),
        Map.entry("dano_extra", "Espada · Añade daño configurable.")
    );

    private final Books books;
    private final ArcaneBooks plugin;
    Catalog(ArcaneBooks plugin, Books books) { this.plugin = plugin; this.books = books; }

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        var sender = source.getSender();
        if (!sender.hasPermission(VIEW) && !sender.hasPermission(DEMO)) return;
        if (args.length == 0 || args[0].equalsIgnoreCase("catalogo")) {
            if (sender instanceof Player player) open(player, 0);
            else sender.sendMessage("ArcaneBooks · " + books.size() + " libros: " + String.join(", ", books.ids()));
            return;
        }
        if (args[0].equalsIgnoreCase("demo") && sender.hasPermission(DEMO) && sender instanceof Player player) {
            if (args.length == 1) {
                for (Material material : List.of(Material.ANVIL, Material.EXPERIENCE_BOTTLE, Material.DIAMOND_AXE,
                    Material.DIAMOND_CHESTPLATE, Material.ELYTRA, Material.CROSSBOW, Material.ARROW, Material.FIREWORK_ROCKET)) {
                    int amount = switch (material) { case EXPERIENCE_BOTTLE, ARROW, FIREWORK_ROCKET -> 32; default -> 1; };
                    deliver(player, new ItemStack(material, amount));
                }
                player.sendMessage(Component.text("Equipo de muestra listo. Abre /arcanebooks para elegir los libros.", NamedTextColor.AQUA));
                return;
            }
            Enchantment enchantment = books.find(args[1].toLowerCase(Locale.ROOT));
            if (enchantment != null && args.length <= 3) {
                int level = enchantment.getMaxLevel();
                if (args.length == 3) {
                    try { level = Integer.parseInt(args[2]); }
                    catch (NumberFormatException e) { level = 0; }
                }
                if (level > 0 && level <= enchantment.getMaxLevel()) {
                    deliver(player, book(enchantment, level, false));
                    return;
                }
                player.sendMessage("Nivel válido: 1–" + enchantment.getMaxLevel());
                return;
            }
        }
        sender.sendMessage("Uso: /arcanebooks [catalogo] o /arcanebooks demo [libro] [nivel] (admin)");
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        if (args.length == 1) return source.getSender().hasPermission(DEMO) ? List.of("catalogo", "demo") : List.of("catalogo");
        if (args.length == 2 && args[0].equals("demo") && source.getSender().hasPermission(DEMO)) return books.ids();
        return List.of();
    }

    private void later(Player player, int page) {
        plugin.getServer().getScheduler().runTask(plugin, () -> { if (player.isOnline()) open(player, page); });
    }
    private void open(Player player, int page) {
        List<String> ids = List.copyOf(books.ids());
        var holder = new Page(page, ids);
        holder.inventory = Bukkit.createInventory(holder, 54, Component.text("ArcaneBooks · Catálogo", NamedTextColor.DARK_AQUA));
        int start = page * 45;
        for (int i = start; i < Math.min(start + 45, ids.size()); i++) {
            var ench = books.find(ids.get(i));
            holder.inventory.setItem(i - start, book(ench, ench.getMaxLevel(), true));
        }
        holder.inventory.setItem(49, button(Material.BOOK, "Página " + (page + 1) + " • " + ids.size() + " libros"));
        if (page > 0) holder.inventory.setItem(45, button(Material.ARROW, "Anterior"));
        if (start + 45 < ids.size()) holder.inventory.setItem(53, button(Material.ARROW, "Siguiente"));
        player.openInventory(holder.inventory);
    }

    private ItemStack book(Enchantment enchantment, int level, boolean preview) {
        var item = new ItemStack(Material.ENCHANTED_BOOK);
        var meta = (EnchantmentStorageMeta)item.getItemMeta();
        meta.addStoredEnchant(enchantment, level, true);
        if (preview) meta.lore(List.of(
            Component.text(DETAILS.getOrDefault(CustomBooks.templateFor(enchantment.getKey().getKey()), "Variante de ArcaneBooks"), NamedTextColor.GRAY),
            Component.text("Nivel máximo: " + enchantment.getMaxLevel(), NamedTextColor.AQUA),
            Component.text("Clic para obtenerlo con permiso de demo.", NamedTextColor.DARK_GRAY)));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack button(Material type, String label) {
        var item = new ItemStack(type);
        var meta = item.getItemMeta();
        meta.displayName(Component.text(label, NamedTextColor.AQUA));
        item.setItemMeta(meta);
        return item;
    }

    private void deliver(Player player, ItemStack item) {
        if (!player.getInventory().addItem(item).isEmpty()) player.sendMessage("Haz espacio en el inventario y vuelve a intentarlo.");
    }

    @EventHandler
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Page page)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !event.getClick().isLeftClick()) return;
        int slot = event.getRawSlot(), index = page.index * 45 + slot;
        if (slot == 45 && page.index > 0) later(player, page.index - 1);
        else if (slot == 53 && (page.index + 1) * 45 < page.ids.size()) later(player, page.index + 1);
        else if (slot >= 0 && slot < 45 && index < page.ids.size() && player.hasPermission(DEMO)) {
            var enchantment = books.find(page.ids.get(index));
            deliver(player, book(enchantment, enchantment.getMaxLevel(), false));
        }
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Page) event.setCancelled(true);
    }

    private static final class Page implements InventoryHolder {
        private final int index;
        private final List<String> ids;
        private Inventory inventory;
        private Page(int index, List<String> ids) { this.index = index; this.ids = ids; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
