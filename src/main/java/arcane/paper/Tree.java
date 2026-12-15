package arcane.paper;

import java.util.*;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

final class Tree {
    private static final AtomicInteger CRACKS = new AtomicInteger(-1);
    private static final List<BlockFace> FACES = List.of(BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST);
    private static final Map<Material, Material> SAPLINGS = Map.of(Material.OAK_LOG, Material.OAK_SAPLING,
        Material.SPRUCE_LOG, Material.SPRUCE_SAPLING, Material.BIRCH_LOG, Material.BIRCH_SAPLING,
        Material.JUNGLE_LOG, Material.JUNGLE_SAPLING, Material.DARK_OAK_LOG, Material.DARK_OAK_SAPLING,
        Material.ACACIA_LOG, Material.ACACIA_SAPLING, Material.CHERRY_LOG, Material.CHERRY_SAPLING,
        Material.PALE_OAK_LOG, Material.PALE_OAK_SAPLING);
    private record Part(Block block, Material type, boolean leaf, int id) {}
    private record Leaf(Block block, int distance) {}

    private final Block root;
    private final ItemStack tool;
    private final int slot;
    private final Material sapling;
    private final List<Block> roots;
    private final Deque<Part> pending;
    private final List<Part> visible = new ArrayList<>();
    private int frame;
    private boolean complete = true;

    private Tree(Block root, ItemStack tool, int slot, Material sapling, List<Block> roots, Deque<Part> pending) {
        this.root = root;
        this.tool = tool;
        this.slot = slot;
        this.sapling = sapling;
        this.roots = roots;
        this.pending = pending;
    }

    static Optional<Tree> plan(Block root, Material log, ItemStack tool, int slot, int level) {
        Material sapling = SAPLINGS.get(log);
        if (sapling == null || !soil(root)) return Optional.empty();
        Set<Block> logs = new HashSet<>(Set.of(root));
        Deque<Block> queue = new ArrayDeque<>(List.of(root));
        int top = root.getY();
        while (!queue.isEmpty()) {
            Block here = queue.remove();
            for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                Block next = here.getRelative(x, y, z);
                if (next.getY() < root.getY() || !Tools.loaded(next) || logs.contains(next) || next.getType() != log) continue;
                if (logs.size() >= 128 || next.getY() - root.getY() > 36 || Math.abs(next.getX() - root.getX()) > 12
                    || Math.abs(next.getZ() - root.getZ()) > 12) return Optional.empty();
                logs.add(next);
                queue.add(next);
                top = Math.max(top, next.getY());
            }
        }
        List<Block> roots = logs.stream().filter(b -> b.getY() == root.getY() && soil(b)).toList();
        if (logs.size() < 2 || roots.size() != 1 && roots.size() != 4) return Optional.empty();
        if (roots.size() == 4 && (level < 2 || level == 2 && top - root.getY() + 1 > 12 || !square(roots))) return Optional.empty();

        Map<Block, Material> leaves = new HashMap<>();
        Deque<Leaf> foliage = new ArrayDeque<>();
        logs.forEach(b -> foliage.add(new Leaf(b, 0)));
        while (!foliage.isEmpty()) {
            Leaf node = foliage.remove();
            if (node.distance() >= 6) continue;
            int distance = node.distance() + 1;
            for (BlockFace face : FACES) {
                Block next = node.block().getRelative(face);
                if (leaves.containsKey(next) || !Tools.loaded(next)
                    || !(next.getBlockData() instanceof Leaves data) || data.isPersistent() || data.getDistance() != distance) continue;
                if (leaves.size() >= 640) return Optional.empty();
                leaves.put(next, next.getType());
                foliage.add(new Leaf(next, distance));
            }
        }
        if (leaves.size() < 5) return Optional.empty();
        Comparator<Block> order = Comparator.comparingInt(Block::getY)
            .thenComparingDouble(b -> b.getLocation().distanceSquared(root.getLocation()));
        var pending = new ArrayDeque<Part>();
        logs.stream().filter(b -> !b.equals(root)).sorted(order)
            .forEach(b -> pending.add(new Part(b, log, false, CRACKS.getAndDecrement())));
        leaves.keySet().stream().sorted(order)
            .forEach(b -> pending.add(new Part(b, leaves.get(b), true, CRACKS.getAndDecrement())));
        return Optional.of(new Tree(root, tool, slot, level == 3 ? sapling : null, roots, pending));
    }

    boolean tick(Player player, Predicate<Block> breaker) {
        if (!Tools.matches(player, root, tool, slot)) { clear(); return false; }
        if (++frame % 3 == 1) {
            if (pending.isEmpty()) {
                if (complete && sapling != null) replant(player);
                return false;
            }
            boolean leaf = pending.element().leaf();
            int height = pending.element().block().getY(), limit = leaf ? 10 : 4;
            while (visible.size() < limit && !pending.isEmpty() && pending.element().leaf() == leaf
                && (leaf || pending.element().block().getY() == height)) {
                Part part = pending.remove();
                if (!valid(part)) { if (!part.leaf()) complete = false; continue; }
                visible.add(part);
                crack(part, .27f);
            }
        } else if (frame % 3 == 2) {
            for (Part part : visible) crack(part, .76f);
        } else {
            for (Part part : visible) {
                Block block = part.block();
                if (!Tools.matches(player, root, tool, slot) || !valid(part)) { if (!part.leaf()) complete = false; continue; }
                var data = block.getBlockData();
                if (!breaker.test(block)) {
                    if (!part.leaf()) { clear(); return false; }
                    continue;
                }
                var center = block.getLocation().add(.5, .5, .5);
                block.getWorld().spawnParticle(Particle.BLOCK, center, part.leaf() ? 5 : 16, .34, .34, .34, .05, data);
                if (!part.leaf()) block.getWorld().playSound(center, Sound.BLOCK_WOOD_BREAK, .35f, .82f);
            }
            clear();
        }
        return true;
    }

    private boolean valid(Part part) {
        if (!Tools.loaded(part.block()) || part.block().getType() != part.type()) return false;
        return !part.leaf() || part.block().getBlockData() instanceof Leaves leaves && !leaves.isPersistent();
    }

    private static void crack(Part part, float damage) {
        Location at = part.block().getLocation();
        for (Player player : at.getWorld().getNearbyPlayers(at, 32)) player.sendBlockDamage(at, damage, part.id());
    }

    void clear() {
        for (Part part : visible) crack(part, 0);
        visible.clear();
    }

    private void replant(Player player) {
        if (roots.stream().anyMatch(b -> !Tools.loaded(b) || !b.isEmpty() || !soil(b))) return;
        int count = player.getInventory().all(sapling).values().stream().mapToInt(ItemStack::getAmount).sum();
        if (count < roots.size()) return;
        for (Block block : roots) {
            if (!Tools.sow(player, block, sapling, sapling)) break;
            block.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, block.getLocation().add(.5, .3, .5), 7, .2, .2, .2, 0);
        }
    }

    private static boolean soil(Block block) { return Tag.DIRT.isTagged(block.getRelative(BlockFace.DOWN).getType()); }
    private static boolean square(List<Block> blocks) {
        int x = blocks.stream().mapToInt(Block::getX).min().orElseThrow();
        int z = blocks.stream().mapToInt(Block::getZ).min().orElseThrow();
        return blocks.stream().allMatch(b -> b.getX() <= x + 1 && b.getZ() <= z + 1);
    }
}
