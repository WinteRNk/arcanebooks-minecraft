package arcane.paper;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CustomBooks {
    private static final Logger LOG = LoggerFactory.getLogger("ArcaneBooks");
    private static final String NAMESPACE = "arcanebooks";
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static volatile Snapshot snapshot;

    public static synchronized Path pack(Path bundled, Path dataDirectory) throws IOException {
        if (snapshot != null) return snapshot.path();
        Path input = dataDirectory.resolve("encantamientos");
        Files.createDirectories(input);
        copyExample(bundled, input, "LEEME.txt");
        copyExample(bundled, input, "planeo_azul.json.ejemplo");
        copyExample(bundled, input, "filo_lunar.json.ejemplo");
        snapshot = load(bundled, input);
        return snapshot.path();
    }

    public static Set<String> retired() {
        return snapshot == null ? Set.of("exterminador") : snapshot.retired();
    }

    public static String templateFor(String id) {
        return snapshot == null ? id : snapshot.templates().getOrDefault(id, id);
    }

    private static void copyExample(Path bundled, Path input, String name) throws IOException {
        try {
            Files.copy(bundled.resolve("examples").resolve(name), input.resolve(name));
        } catch (FileAlreadyExistsException ignored) {
            // Conserva las notas o los ejemplos que haya editado el jugador.
        }
    }

    private static Snapshot load(Path bundled, Path input) throws IOException {
        Path root = Files.createTempDirectory("arcanebooks-pack-");
        root.toFile().deleteOnExit();
        Files.copy(bundled.resolve("pack.mcmeta"), root.resolve("pack.mcmeta"));
        root.resolve("pack.mcmeta").toFile().deleteOnExit();
        Path data = directory(directory(root.resolve("data")).resolve(NAMESPACE));
        Path enchantments = directory(data.resolve("enchantment"));
        Path tags = directory(directory(data.resolve("tags")).resolve("enchantment"));
        copyBundledData(bundled, data);
        Map<String, String> templates = new HashMap<>();
        Set<String> retiredKeys = new HashSet<>(Set.of("exterminador"));
        Map<ExclusiveGroup, JsonArray> members = new EnumMap<>(ExclusiveGroup.class);
        for (ExclusiveGroup group : ExclusiveGroup.values()) {
            JsonArray values = new JsonArray();
            group.initialMembers.forEach(values::add);
            members.put(group, values);
        }
        try (var sources = Files.list(input)) {
            for (Path source : sources.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList()) {
                String file = source.getFileName().toString();
                String id = file.substring(0, file.length() - 5);
                try {
                    Definition definition = prepareDefinition(bundled, source, file, id);
                    write(enchantments.resolve(file), JSON.toJson(definition.enchantment()));
                    if (definition.retired()) {
                        retiredKeys.add(id);
                        continue;
                    }
                    if (definition.group() != null) {
                        members.get(definition.group()).add(NAMESPACE + ":" + id);
                    }
                    templates.put(id, definition.preset());
                } catch (IOException | RuntimeException e) {
                    LOG.warn("Se omitió {}: {}", file, e.getMessage());
                }
            }
        }

        for (var entry : members.entrySet()) {
            JsonObject tag = new JsonObject();
            tag.add("values", entry.getValue());
            write(tags.resolve(entry.getKey().tag + ".json"), JSON.toJson(tag));
        }
        LOG.info("ArcaneBooks: {} encantamientos adicionales activos", templates.size());
        return new Snapshot(root, Map.copyOf(templates), Set.copyOf(retiredKeys));
    }

    private static Definition prepareDefinition(Path bundled, Path source, String file, String id) throws IOException {
        if (!id.matches("[a-z0-9_]{1,48}")) throw new IllegalArgumentException("Usa minúsculas, números y guiones bajos en el archivo");
        Path builtin = bundled.resolve("data").resolve(NAMESPACE).resolve("enchantment").resolve(file);
        if (Files.exists(builtin)) throw new IllegalArgumentException("Ese identificador ya es parte de ArcaneBooks");
        JsonObject definition = read(source);
        String label = requiredText(definition, "nombre");
        String preset = requiredText(definition, "plantilla");
        boolean retired = preset.equals("exterminador");
        if (retired) label += " (retirado)";
        JsonObject result = template(bundled, preset, definition);
        int limit = result.get("max_level").getAsInt();
        int max = integer(definition, "nivel_maximo", limit, 1, limit);
        result.addProperty("max_level", max);
        result.addProperty("anvil_cost", integer(definition, "coste_yunque", result.get("anvil_cost").getAsInt(), 1, 10));
        JsonObject title = new JsonObject();
        title.addProperty("text", label);
        result.add("description", title);
        ExclusiveGroup group = ExclusiveGroup.forPreset(preset);
        if (group != null) result.addProperty("exclusive_set", "#" + NAMESPACE + ":" + group.tag);
        return new Definition(preset, result, retired, group);
    }

    private static void copyBundledData(Path bundled, Path data) throws IOException {
        for (String folder : List.of("enchantment", "tags/enchantment")) {
            try (var entries = Files.list(bundled.resolve("data").resolve(NAMESPACE).resolve(folder))) {
                for (Path entry : entries.toList()) {
                    Path destination = data.resolve(folder).resolve(entry.getFileName().toString());
                    Files.copy(entry, destination);
                    destination.toFile().deleteOnExit();
                }
            }
        }
    }

    private static JsonObject template(Path bundled, String preset, JsonObject config) throws IOException {
        if (preset.equals("dano_extra")) {
            var blade = read(bundled.resolve("examples").resolve("dano_extra.template.json"));
            double base = decimal(config, "dano_base", 1);
            double perLevel = decimal(config, "dano_por_nivel", .5);
            var amount = blade.getAsJsonObject("effects").getAsJsonArray("minecraft:damage").get(0)
                .getAsJsonObject().getAsJsonObject("effect").getAsJsonObject("value");
            amount.addProperty("base", base);
            amount.addProperty("per_level_above_first", perLevel);
            return blade;
        }
        if (!preset.matches("[a-z0-9_]{1,48}")) throw new IllegalArgumentException("Plantilla inválida");
        Path file = bundled.resolve("data").resolve(NAMESPACE).resolve("enchantment").resolve(preset + ".json");
        if (!Files.isRegularFile(file)) throw new IllegalArgumentException("Plantilla desconocida: " + preset);
        return read(file);
    }

    private static JsonObject read(Path file) throws IOException {
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static String requiredText(JsonObject data, String field) {
        if (!(data.get(field) instanceof JsonPrimitive value) || !value.isString()) {
            throw new IllegalArgumentException("Falta el texto " + field);
        }
        String result = value.getAsString().strip();
        if (result.isEmpty() || result.length() > 70 || result.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Texto inválido en " + field);
        }
        return result;
    }

    private static int integer(JsonObject data, String field, int fallback, int min, int max) {
        if (!data.has(field)) return fallback;
        if (!(data.get(field) instanceof JsonPrimitive value) || !value.isNumber()) {
            throw new IllegalArgumentException(field + " debe ser un número entero");
        }
        int n;
        try {
            n = value.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(field + " debe ser un número entero entre " + min + " y " + max, e);
        }
        if (n < min || n > max) throw new IllegalArgumentException(field + " debe estar entre " + min + " y " + max);
        return n;
    }

    private static double decimal(JsonObject data, String field, double fallback) {
        if (!data.has(field)) return fallback;
        if (!(data.get(field) instanceof JsonPrimitive value) || !value.isNumber()) {
            throw new IllegalArgumentException(field + " debe ser un número");
        }
        double n = value.getAsDouble();
        if (!Double.isFinite(n) || n < 0 || n > 5) throw new IllegalArgumentException(field + " debe estar entre 0 y 5");
        return n;
    }

    private static Path directory(Path path) throws IOException {
        Files.createDirectory(path);
        path.toFile().deleteOnExit();
        return path;
    }

    private static void write(Path path, String contents) throws IOException {
        Files.writeString(path, contents, StandardCharsets.UTF_8);
        path.toFile().deleteOnExit();
    }

    private enum ExclusiveGroup {
        DAMAGE("dano_extra", "extras_dano",
                List.of("minecraft:sharpness", "minecraft:smite", "minecraft:bane_of_arthropods")),
        DURABILITY("conservacion", "extras_durabilidad",
                List.of("minecraft:unbreaking", NAMESPACE + ":conservacion"));

        private final String preset;
        private final String tag;
        private final List<String> initialMembers;

        ExclusiveGroup(String preset, String tag, List<String> initialMembers) {
            this.preset = preset;
            this.tag = tag;
            this.initialMembers = initialMembers;
        }

        private static ExclusiveGroup forPreset(String preset) {
            for (ExclusiveGroup group : values()) {
                if (group.preset.equals(preset)) return group;
            }
            return null;
        }
    }

    private record Definition(String preset, JsonObject enchantment, boolean retired, ExclusiveGroup group) {}

    private record Snapshot(Path path, Map<String, String> templates, Set<String> retired) {}
}
