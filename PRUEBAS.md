# Verificación de ArcaneBooks 1.0.7-demo

La prueba usa Paper 26.2 build 135 y Java 25, con bloques reales y un jugador simulado. No reproduce clics del cliente, la aplicación en un yunque ni los objetos que caen al romper bloques.

| Encantamiento | Comprobaciones |
| --- | --- |
| Excavación | Nivel I: hasta tres vecinos. Nivel II: hasta cinco. El centro y el material distinto no se vuelven a romper; cambiar de ranura interrumpe el trabajo. |
| Veta Viva | Tope de cinco menas adicionales para el caso de nivel II. No cruza una diagonal desconectada ni mezcla tipos de mineral. |
| Tala | Rechaza columnas sin hojas o con hojas persistentes. Con un tronco superior y cinco hojas naturales, procesa las seis piezas. |

**Resultado en 1.0.7-demo:** 10 de 10 comprobaciones: las ocho de herramientas y dos de registro. Paper omite la variante con nivel 2.5 y registra la variante posterior con nivel 2. Se verificó también el aviso en la consola, con el archivo y el campo que fallaron. En 1.0.5-demo y 1.0.6-demo ya habían pasado las ocho comprobaciones de herramientas.

El vuelo rasante, el garfio, el alcance, la atracción, el agarre y los demás efectos de `Equipment` no están cubiertos por estas pruebas.

## Repetir la prueba

Solo en un servidor **desechable**: la prueba coloca y retira bloques. Con JDK 25 en Linux o WSL, inicia una vez un Paper 26.2 build 135 para generar `libraries/` y detenlo. Ejecuta:

```bash
bash tests/paper/compilar.sh /ruta/al/paper-de-pruebas ./ArcaneToolChecks.jar
```

Pon temporalmente `ArcaneToolChecks.jar` y el JAR de ArcaneBooks en `plugins/`. Copia los dos JSON de `tests/paper/fixtures/` a `plugins/ArcaneBooks/encantamientos/` (crea esa carpeta si no existe). Al arrancar, comprueba que la consola muestra:

```text
Se omitió a_nivel_fraccionario.json: nivel_maximo debe ser un número entero entre 1 y 2
ARCANE_TOOL_CHECKS_PASS 10
```

No instales el JAR de pruebas ni las plantillas de prueba en producción.

## Prueba manual pendiente

- Aplica Excavación II a una pala en un yunque y usa la pala sobre un parche del mismo material.
- Aplica Hemorragia a un hacha y da un solo golpe cargado a un objetivo que sobreviva para comprobar los tres pulsos. Los pulsos se verificaron anteriormente en Paper; esta ejecución automatizada no vuelve a probarlos.

SHA-256 del JAR 1.0.7-demo: `36f01eaee8340b0e98e063abfd3bdcabfb4c5ebc101d6f09694b8245f337560e`.
