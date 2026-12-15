package arcane.checks;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

/** Prueba de integración para un mundo desechable de Paper. No requiere clientes. */
public final class ToolChecks extends JavaPlugin {
    private final UUID id = UUID.randomUUID();
    private final Set<Block> broken = new HashSet<>();
    private World world;
    private ItemStack held;
    private int slot;
    private Location position;
    private int checks;

    @Override
    public void onEnable() {
        getServer().getScheduler().runTask(this, () -> {
            try {
                runChecks();
                getLogger().info("ARCANE_TOOL_CHECKS_PASS " + checks);
            } catch (Throwable error) {
                getLogger().log(java.util.logging.Level.SEVERE, "ARCANE_TOOL_CHECKS_FAIL", error);
            }
        });
    }

    private void runChecks() throws ReflectiveOperationException {
        var plugin = getServer().getPluginManager().getPlugin("ArcaneBooks");
        if (plugin == null || !plugin.isEnabled()) throw new AssertionError("ArcaneBooks no está habilitado.");
        check(Registry.ENCHANTMENT.get(new NamespacedKey("arcanebooks", "a_nivel_fraccionario")) == null,
                "No se registra la plantilla con nivel fraccionario");
        var valid = Registry.ENCHANTMENT.get(new NamespacedKey("arcanebooks", "z_nivel_entero"));
        check(valid != null && valid.getMaxLevel() == 2,
                "La plantilla válida siguiente sí se registra con su nivel");
        var field = plugin.getClass().getDeclaredField("tools");
        field.setAccessible(true);
        Object tools = field.get(plugin);
        Class<?> tree = Class.forName("arcane.paper.Tree", true, plugin.getClass().getClassLoader());
        Method dig = method(tools.getClass(), "excavate", Player.class, Block.class,
                Material.class, ItemStack.class, int.class, int.class);
        Method vein = method(tools.getClass(), "connected", Player.class, Block.class,
                Material.class, int.class, ItemStack.class, int.class);
        Method plan = method(tree, "plan", Block.class, Material.class, ItemStack.class, int.class, int.class);
        Method tick = method(tree, "tick", Player.class, Predicate.class);
        world = Bukkit.getWorlds().getFirst();
        world.getChunkAt(0, 0);
        int y = 120;
        Block root = world.getBlockAt(4, y, 4);
        position = root.getLocation();
        Player player = player();
        held = new ItemStack(Material.DIAMOND_SHOVEL);
        fillSoil(root);
        Block foreign = root.getRelative(0, 0, 1);
        foreign.setType(Material.STONE, false);
        dig.invoke(tools, player, root, Material.DIRT, held, 0, 1);
        check(broken.size() == 3 && foreign.getType() == Material.STONE && !broken.contains(root),
                "Excavación I rompe tres vecinos y deja el material distinto");
        broken.clear();
        fillSoil(root);
        foreign.setType(Material.STONE, false);
        dig.invoke(tools, player, root, Material.DIRT, held, 0, 2);
        check(broken.size() == 5 && foreign.getType() == Material.STONE && !broken.contains(root),
                "Excavación II rompe cinco vecinos sin volver a romper el centro");
        broken.clear();
        fillSoil(root);
        slot = 1;
        dig.invoke(tools, player, root, Material.DIRT, held, 0, 2);
        check(broken.isEmpty(), "Excavación no continúa si se cambia de ranura");
        slot = 0;

        root = world.getBlockAt(8, y, 8);
        position = root.getLocation();
        held = new ItemStack(Material.DIAMOND_PICKAXE);
        root.setType(Material.AIR, false);
        for (int z = 1; z <= 6; z++) root.getRelative(0, 0, z).setType(Material.IRON_ORE, false);
        Block copper = root.getRelative(-1, 0, 0);
        Block diagonal = root.getRelative(1, 0, -1);
        copper.setType(Material.COPPER_ORE, false);
        diagonal.setType(Material.IRON_ORE, false);
        root.getRelative(1, 0, 0).setType(Material.AIR, false);
        root.getRelative(0, 0, -1).setType(Material.AIR, false);
        vein.invoke(tools, player, root, Material.IRON_ORE, 5, held, 0);
        check(broken.size() == 5 && root.getRelative(0, 0, 6).getType() == Material.IRON_ORE,
                "Veta Viva respeta el tope de cinco menas extra");
        check(copper.getType() == Material.COPPER_ORE && diagonal.getType() == Material.IRON_ORE,
                "Veta Viva no cruza diagonales desconectadas ni mezcla minerales");

        root = world.getBlockAt(12, y, 4);
        position = root.getLocation();
        held = new ItemStack(Material.DIAMOND_AXE);
        broken.clear();
        root.setType(Material.AIR, false);
        root.getRelative(0, -1, 0).setType(Material.DIRT, false);
        Block trunk = root.getRelative(0, 1, 0);
        trunk.setType(Material.OAK_LOG, false);
        var leaves = java.util.List.of(trunk.getRelative(1, 0, 0), trunk.getRelative(-1, 0, 0),
                trunk.getRelative(0, 0, 1), trunk.getRelative(0, 0, -1), trunk.getRelative(0, 1, 0));
        check(((Optional<?>) plan.invoke(null, root, Material.OAK_LOG, held, 0, 1)).isEmpty(),
                "Tala no trata como árbol una columna sin follaje");
        for (Block leaf : leaves) leaf(leaf, true);
        check(((Optional<?>) plan.invoke(null, root, Material.OAK_LOG, held, 0, 1)).isEmpty(),
                "Tala ignora hojas persistentes colocadas a mano");
        for (Block leaf : leaves) leaf(leaf, false);
        Object job = ((Optional<?>) plan.invoke(null, root, Material.OAK_LOG, held, 0, 1)).orElseThrow();
        Predicate<Block> breaker = this::breakBlock;
        for (int i = 0; i < 30 && Boolean.TRUE.equals(tick.invoke(job, player, breaker)); i++) {
            // Avanza las etapas de animación y rotura sin conectar un cliente.
        }
        check(broken.size() == 6 && trunk.isEmpty() && leaves.stream().allMatch(Block::isEmpty),
                "Tala procesa un tronco y cinco hojas naturales");
    }

    private static Method method(Class<?> type, String name, Class<?>... params) throws ReflectiveOperationException {
        Method m = type.getDeclaredMethod(name, params);
        m.setAccessible(true);
        return m;
    }

    private void fillSoil(Block root) {
        root.setType(Material.AIR, false);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            if (x != 0 || z != 0) root.getRelative(x, 0, z).setType(Material.DIRT, false);
        }
    }

    private static void leaf(Block block, boolean persistent) {
        Leaves data = (Leaves) Material.OAK_LEAVES.createBlockData();
        data.setPersistent(persistent);
        data.setDistance(1);
        block.setBlockData(data, false);
    }

    private boolean breakBlock(Block block) {
        broken.add(block);
        block.setType(Material.AIR, false);
        return true;
    }

    private Player player() {
        var loader = Player.class.getClassLoader();
        var inventory = (PlayerInventory) Proxy.newProxyInstance(loader, new Class<?>[]{PlayerInventory.class},
                (proxy, m, args) -> switch (m.getName()) {
                    case "getHeldItemSlot" -> slot;
                    case "getItemInMainHand" -> held;
                    default -> throw new UnsupportedOperationException(m.getName());
                });
        return (Player) Proxy.newProxyInstance(loader, new Class<?>[]{Player.class},
                (proxy, m, args) -> switch (m.getName()) {
                    case "isOnline" -> true;
                    case "getUniqueId" -> id;
                    case "getGameMode" -> GameMode.SURVIVAL;
                    case "getWorld" -> world;
                    case "getLocation" -> position.clone();
                    case "getInventory" -> inventory;
                    case "breakBlock" -> breakBlock((Block) args[0]);
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
        getLogger().info("OK " + label);
    }
}
