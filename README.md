# ArcaneBooks 1.0.7-demo

Catálogo y demostración de encantamientos para Paper. Incluye libros nativos de Minecraft y plantillas JSON para definir variantes.

## Instalar y jugar

1. Usa Paper 26.2 (build 135) con Java 25. No hacen falta mods del cliente.
2. Con el servidor detenido, coloca [ArcaneBooks-Paper-26.2-1.0.7-demo.jar](downloads/ArcaneBooks-Paper-26.2-1.0.7-demo.jar?raw=true) en `plugins/`. Si actualizas, reemplaza el JAR anterior sin borrar la carpeta de datos.
3. Usa `/arcanebooks` o `/ab` para abrir el catálogo. Los operadores pueden obtener libros con `/arcanebooks demo garfio 3` o desde el catálogo. Los libros se aplican con el yunque.

## Compilar

Con JDK 25 y Maven, ejecuta `mvn clean package`. Paper proporciona las dependencias de ejecución. El JAR se genera en `target/`.

## Verificación

Sigue siendo una demo: no define cómo se consiguen los libros en supervivencia. Consulta [PRUEBAS.md](PRUEBAS.md) para distinguir las comprobaciones automatizadas de las pruebas manuales.

Proyecto independiente de Winter’s Lab.
