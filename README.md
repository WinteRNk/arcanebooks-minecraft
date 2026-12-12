# ArcaneBooks 1.0.5-demo

[Descargar JAR para Paper](downloads/ArcaneBooks-Paper-26.2-1.0.5-demo.jar?raw=true)

Catálogo y demostración de encantamientos para Paper. Incluye libros nativos de Minecraft y plantillas JSON para definir variantes.

## Instalar y jugar

1. Usa Paper 26.2 (build 135) con Java 25. No hacen falta mods del cliente.
2. Con el servidor detenido, coloca `ArcaneBooks-Paper-26.2-1.0.5-demo.jar` en `plugins/`. Si actualizas, reemplaza el JAR anterior sin borrar la carpeta de datos.
3. Usa `/arcanebooks` o `/ab` para abrir el catálogo. Los operadores pueden obtener libros con `/arcanebooks demo garfio 3` o desde el catálogo. Los libros se aplican con el yunque.

## Compilar

Con JDK 25 y Maven, ejecuta `mvn clean package`. Paper proporciona las dependencias de ejecución. El JAR se genera en `target/`.

## Verificación

Versión de demostración. En Paper se comprobaron los tres pulsos de Hemorragia tras un golpe cargado. No define cómo se consiguen los libros en una partida de supervivencia.

Proyecto independiente de Winter’s Lab.
