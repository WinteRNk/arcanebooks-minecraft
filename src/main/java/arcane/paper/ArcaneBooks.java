package arcane.paper;

import org.bukkit.plugin.java.JavaPlugin;

public final class ArcaneBooks extends JavaPlugin {
    private Equipment equipment;
    private Tools tools;

    @Override
    public void onEnable() {
        Books books = new Books();
        if (books.size() < 20) {
            getLogger().severe("Faltan encantamientos en el registro. Comprueba que el datapack ArcaneBooks esté habilitado.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        var catalog = new Catalog(this, books);
        equipment = new Equipment(this, books);
        tools = new Tools(this, books);
        var combat = new Combat(this, books);
        var manager = getServer().getPluginManager();
        for (var listener : java.util.List.of(catalog, equipment, tools, combat)) manager.registerEvents(listener, this);
        registerCommand("arcanebooks", "Catálogo de ArcaneBooks", java.util.List.of("ab"), catalog);
        getServer().getScheduler().runTaskTimer(this, equipment::tick, 1, 1);
        getServer().getScheduler().runTaskTimer(this, tools::tick, 1, 1);
        getLogger().info("ArcaneBooks: " + books.size() + " libros activos.");
    }

    @Override
    public void onDisable() {
        if (equipment != null) equipment.close();
        if (tools != null) tools.close();
    }
}
