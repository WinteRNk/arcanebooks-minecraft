package arcane.paper;

import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.nio.file.FileSystems;
import net.kyori.adventure.text.Component;

public final class Bootstrap implements PluginBootstrap {
    @Override
    public void bootstrap(BootstrapContext context) {
        try (var jar = FileSystems.newFileSystem(context.getPluginSource())) {
            var pack = CustomBooks.pack(jar.getPath("/pack"), context.getDataDirectory());
            context.getLifecycleManager().registerEventHandler(LifecycleEvents.DATAPACK_DISCOVERY, event -> {
                try {
                    var discovered = event.registrar().discoverPack(pack, "libros", cfg -> cfg
                        .title(Component.text("ArcaneBooks")).autoEnableOnServerStart(true));
                    if (discovered == null) throw new IllegalStateException("Paper rechazó el datapack de ArcaneBooks");
                } catch (IOException e) {
                    throw new IllegalStateException("No se pudo habilitar el datapack de ArcaneBooks", e);
                }
            });
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo preparar el registro de ArcaneBooks", e);
        }
    }
}
