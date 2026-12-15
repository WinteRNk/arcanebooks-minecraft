package arcane.paper;

import java.util.*;
import java.util.Comparator;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;

final class Tools implements Listener {
    private static final Set<Material> SOIL = Set.of(Material.DIRT, Material.GRASS_BLOCK, Material.COARSE_DIRT,
        Material.ROOTED_DIRT, Material.SAND, Material.RED_SAND, Material.GRAVEL, Material.CLAY, Material.SOUL_SAND);
    private static final Map<Material, Material> CROPS = Map.of(Material.WHEAT, Material.WHEAT_SEEDS,
        Material.BEETROOTS, Material.BEETROOT_SEEDS, Material.CARROTS, Material.CARROT, Material.POTATOES, Material.POTATO);
    private final ArcaneBooks plugin;
    private final Books books;
    private final Set<UUID> chaining = new HashSet<>();
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();
    private final Map<UUID, Tree> jobs = new HashMap<>();

    Tools(ArcaneBooks plugin, Books books) {
        this.plugin = plugin;
        this.books = books;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (chaining.contains(id) || player.getGameMode() != GameMode.SURVIVAL || !event.isDropItems()) return;
        ItemStack tool = player.getInventory().getItemInMainHand().clone();
        Block root = event.getBlock();
        Material type = root.getType();
        int vein = books.level(tool, "veta_viva"), dig = books.level(tool, "excavacion"), tala = books.level(tool, "tala");
        int shears = books.level(tool, "cizalla"), harvest = books.level(tool, "cosecha"), sow = books.level(tool, "siembra");
        boolean tree = tala > 0 && Tag.LOGS.isTagged(type) && !jobs.containsKey(id);
        boolean ore = vein > 0 && (type.name().endsWith("_ORE") || type == Material.ANCIENT_DEBRIS);
        boolean soil = dig > 0 && SOIL.contains(type);
        boolean leaf = shears > 0 && player.isSneaking() && Tag.LEAVES.isTagged(type);
        boolean crop = (harvest > 0 || sow > 0) && ripe(root);
        if (!(tree || ore || soil || leaf || crop)) return;
        int slot = player.getInventory().getHeldItemSlot();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!root.isEmpty() || !matches(player, root, tool, slot)) return;
            chain(player, () -> {
                if (tree && ready(player, "tala"))
                    Tree.plan(root, type, tool, slot, tala).ifPresent(job -> {
                        jobs.put(id, job);
                        delay(player, "tala", 120 - 20 * tala);
                    });
                else if (ore && ready(player, "veta")) {
                    delay(player, "veta", 180 - 20 * vein);
                    connected(player, root, type, new int[]{0, 3, 5, 8}[vein], tool, slot);
                } else if (leaf) connected(player, root, type, new int[]{0, 3, 5, 8}[shears], tool, slot);
                else if (soil && (dig == 2 || ready(player, "excavacion"))) {
                    excavate(player, root, type, tool, slot, dig);
                } else if (crop) crops(player, root, type, tool, slot, harvest, sow);
            });
        });
    }

    private void excavate(Player player, Block root, Material type, ItemStack tool, int slot, int dig) {
        if (dig == 1) delay(player, "excavacion", 70);
        int remaining = dig == 1 ? 3 : 5;
        for (Block block : square(root, 1)) {
            if (remaining == 0 || !matches(player, root, tool, slot)) break;
            if (loaded(block) && block.getType() == type && player.breakBlock(block)) remaining--;
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void stripDrops(BlockDropItemEvent event) {
        if (books.level(event.getPlayer().getInventory().getItemInMainHand(), "corte_limpio") == 0) return;
        Material original = event.getBlockState().getType();
        Material stripped = stripped(original);
        if (stripped == null) return;
        for (var item : event.getItems()) {
            if (item.getItemStack().getType() == original)
                item.setItemStack(new ItemStack(stripped, item.getItemStack().getAmount()));
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void interact(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Block root = event.getClickedBlock();
        if (root == null || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND
            || player.getGameMode() != GameMode.SURVIVAL || !player.isSneaking()
            || event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        ItemStack tool = player.getInventory().getItemInMainHand().clone();
        if (books.level(tool, "corte_limpio") > 0 && ready(player, "corte_limpio") && stripChain(player, root, tool)) {
            event.setCancelled(true);
            delay(player, "corte_limpio", 20);
            return;
        }
        if (tool.getType() != Material.SHEARS) return;
        int level = books.level(tool, "poda");
        int type = plant(root.getType());
        if (level == 0 || type == 0) return;
        int direction = type <= 2 ? 1 : -1;
        Block base = root, tip = root;
        for (int i = 0; i < 64 && plant(base.getRelative(0, -direction, 0).getType()) == type; i++) base = base.getRelative(0, -direction, 0);
        for (int i = 0; i < 64 && plant(tip.getRelative(0, direction, 0).getType()) == type; i++) tip = tip.getRelative(0, direction, 0);
        if (tip.equals(base) || plant(tip.getRelative(0, direction, 0).getType()) == type) return;
        event.setCancelled(true);
        int slot = player.getInventory().getHeldItemSlot();
        var first = tip;
        var preserved = base;
        chain(player, () -> {
            Block next = first;
            for (int i = 0; i < 3 * level && !next.equals(preserved) && matches(player, root, tool, slot); i++) {
                if (!player.breakBlock(next)) break;
                next = next.getRelative(0, -direction, 0);
            }
        });
    }

    private boolean stripChain(Player player, Block root, ItemStack axe) {
        Material original = root.getType();
        Material stripped = stripped(original);
        if (stripped == null) return false;
        var inventory = player.getInventory();
        int slot = inventory.getHeldItemSlot(), changed = 0;
        Queue<Block> queue = new ArrayDeque<>(List.of(root));
        Set<Block> seen = new HashSet<>(Set.of(root));
        while (!queue.isEmpty() && changed < 5 && matches(player, root, axe, slot)) {
            Block block = queue.remove();
            if (block.getType() != original) continue;
            var destination = Bukkit.createBlockData(stripped);
            if (destination instanceof org.bukkit.block.data.Orientable to
                && block.getBlockData() instanceof org.bukkit.block.data.Orientable from) to.setAxis(from.getAxis());
            if (!place(player, block, destination, axe)) continue;
            changed++;
            player.damageItemStack(EquipmentSlot.HAND, 1);
            for (BlockFace face : List.of(BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST)) {
                Block next = block.getRelative(face);
                if (seen.add(next) && loaded(next) && next.getType() == original) queue.add(next);
            }
        }
        if (changed > 0) root.getWorld().playSound(root.getLocation(), Sound.ITEM_AXE_STRIP, 1, 1);
        return changed > 0;
    }

    private void crops(Player player, Block root, Material type, ItemStack tool, int slot, int harvest, int sow) {
        int budget = sow == 1 ? 1 : sow == 2 ? 3 : 0;
        if (budget > 0 && plantSeed(player, root, type)) budget--;
        if (harvest == 0 || !ready(player, "cosecha")) return;
        delay(player, "cosecha", 35);
        int remaining = harvest * 2;
        for (Block block : square(root, harvest)) {
            if (remaining == 0 || !matches(player, root, tool, slot)) break;
            if (!loaded(block) || !ripe(block)) continue;
            Material seed = block.getType();
            if (!player.breakBlock(block)) continue;
            remaining--;
            if (budget > 0 && plantSeed(player, block, seed)) budget--;
        }
    }

    private boolean plantSeed(Player player, Block place, Material crop) {
        return CROPS.containsKey(crop) && place.getRelative(BlockFace.DOWN).getType() == Material.FARMLAND
            && sow(player, place, crop, CROPS.get(crop));
    }

    static boolean sow(Player player, Block place, Material block, Material ingredient) {
        if (!place.isEmpty()) return false;
        int slot = player.getInventory().first(ingredient);
        if (slot < 0) return false;
        ItemStack seed = player.getInventory().getItem(slot);
        if (!place(player, place, Bukkit.createBlockData(block), seed)) return false;
        seed.setAmount(seed.getAmount() - 1);
        player.getInventory().setItem(slot, seed);
        return true;
    }

    private static boolean place(Player player, Block at, org.bukkit.block.data.BlockData data, ItemStack item) {
        var previous = at.getState();
        var check = new BlockCanBuildEvent(at, player, data, true, EquipmentSlot.HAND);
        if (!check.callEvent() || !check.isBuildable()) return false;
        at.setBlockData(data, false);
        var event = new BlockPlaceEvent(at, previous, at.getRelative(BlockFace.DOWN), item, player, true, EquipmentSlot.HAND);
        if (!event.callEvent() || !event.canBuild()) {
            previous.update(true, false);
            return false;
        }
        return true;
    }

    private void connected(Player player, Block root, Material type, int max, ItemStack tool, int slot) {
        Set<Block> seen = new HashSet<>(Set.of(root));
        Queue<Block> queue = new ArrayDeque<>(List.of(root));
        int count = 0;
        while (!queue.isEmpty() && count < max && matches(player, root, tool, slot)) {
            Block here = queue.remove();
            if (!here.equals(root)) {
                if (here.getType() != type || !player.breakBlock(here)) continue;
                count++;
            }
            for (BlockFace face : List.of(BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST)) {
                Block next = here.getRelative(face);
                if (seen.add(next) && loaded(next) && next.getType() == type) queue.add(next);
            }
        }
    }

    void tick() {
        for (var iterator = jobs.entrySet().iterator(); iterator.hasNext(); ) {
            var entry = iterator.next();
            var player = Bukkit.getPlayer(entry.getKey());
            if (player == null || player.isDead()) { entry.getValue().clear(); iterator.remove(); continue; }
            Tree job = entry.getValue();
            boolean[] keep = {false};
            chain(player, () -> keep[0] = job.tick(player, player::breakBlock));
            if (!keep[0]) iterator.remove();
        }
    }

    @EventHandler public void quit(PlayerQuitEvent event) { cooldowns.remove(event.getPlayer().getUniqueId()); var job = jobs.remove(event.getPlayer().getUniqueId()); if (job != null) job.clear(); }

    void close() { jobs.values().forEach(Tree::clear); jobs.clear(); }
    private void chain(Player player, Runnable action) {
        UUID id = player.getUniqueId();
        chaining.add(id);
        try { action.run(); } finally { chaining.remove(id); }
    }

    private boolean ready(Player player, String name) {
        return cooldowns.getOrDefault(player.getUniqueId(), Map.of()).getOrDefault(name, -1L) <= Bukkit.getCurrentTick();
    }
    private void delay(Player player, String name, int ticks) {
        cooldowns.computeIfAbsent(player.getUniqueId(), ignored -> new HashMap<>()).put(name, (long)Bukkit.getCurrentTick() + ticks);
    }

    static boolean matches(Player player, Block root, ItemStack original, int slot) {
        if (!player.isOnline() || player.getGameMode() != GameMode.SURVIVAL || player.getWorld() != root.getWorld()
            || player.getInventory().getHeldItemSlot() != slot || player.getLocation().distanceSquared(root.getLocation()) > 1600) return false;
        var current = player.getInventory().getItemInMainHand();
        return current.getType() == original.getType() && current.getEnchantments().equals(original.getEnchantments());
    }
    static boolean loaded(Block block) { return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4); }
    private static boolean ripe(Block block) {
        return CROPS.containsKey(block.getType()) && block.getBlockData() instanceof Ageable age && age.getAge() == age.getMaximumAge();
    }
    private static List<Block> square(Block root, int radius) {
        var blocks = new ArrayList<Block>();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++)
            if ((x != 0 || z != 0) && x * x + z * z <= radius * radius + 1) blocks.add(root.getRelative(x, 0, z));
        blocks.sort(Comparator.comparingDouble(b -> b.getLocation().distanceSquared(root.getLocation())));
        return blocks;
    }
    private static Material stripped(Material original) {
        if (!Tag.LOGS.isTagged(original) || original.name().startsWith("STRIPPED_")) return null;
        return Material.getMaterial("STRIPPED_" + original.name());
    }
    private static int plant(Material type) {
        return switch (type) {
            case KELP, KELP_PLANT -> 1;
            case TWISTING_VINES, TWISTING_VINES_PLANT -> 2;
            case WEEPING_VINES, WEEPING_VINES_PLANT -> 3;
            case CAVE_VINES, CAVE_VINES_PLANT -> 4;
            case VINE -> 5;
            default -> 0;
        };
    }
}
