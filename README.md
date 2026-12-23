# BioCycling

App de Android para ajustar la bici a cada ciclista, pensada para los niños de un club. Gratis y sin publicidad.

- **Medidas** paso a paso, con un dibujo por pregunta.
- **Su bici**: 62 modelos de 18 marcas con geometría y guía de tallas. Si no está, se escribe y la app la busca en internet y lee la tabla de la página.
- **Riesgos**: compara cómo lleva cada pieza con cómo debería ir y dice qué zonas suele cargar esa diferencia.
- **Posición de cada pieza**: bielas, sillín, manillar, potencia, manetas y pies, con cuánto moverla si se apunta cómo está.
- **Cámara**: graba 15 segundos de lado y una red neuronal (MediaPipe Pose) mide rodilla, cadera, tronco, hombro y codo en cada pedalada. Los puntos se pueden corregir a mano.
- **Dolores**: mapa del cuerpo, señales de alarma, ajustes relacionados y ejercicios.
- **Privacidad**: los datos del ciclista y los vídeos no salen del móvil, y los vídeos se borran al terminar. Al buscar una bici solo se envían la marca y el modelo.

No es un producto sanitario ni sustituye a un médico, un fisioterapeuta o un biomecánico.

## Instalar

Descarga la última APK desde [Releases](https://github.com/pgop83-cell/BioCycling/releases/latest). Necesita Android 9 o posterior.

## Cómo se actualiza

Al abrirse, y dos veces al día con wifi, la app consulta la última release de este repositorio. Si la versión es mayor que la instalada, descarga la APK, comprueba su SHA-256 y la instala. La primera vez Android pide permiso. Con Android 12 o posterior, las siguientes pueden instalarse sin preguntar.

Para publicar una versión:

1. Sube el número en `version.properties` y apunta los cambios en `CHANGELOG.md`.
2. Fusiona en `main`. El flujo `Android` compila, firma y publica la release.

El paso 2 necesita dos secretos en *Settings > Secrets and variables > Actions*:

| Secreto | Contenido |
| --- | --- |
| `BIOCYCLING_KEYSTORE_B64` | La clave de firma en base64 (`base64 -w0 biocycling.jks`) |
| `BIOCYCLING_KEYSTORE_PASSWORD` | Su contraseña |

La clave no está en el repositorio y no se puede perder: Android solo acepta actualizaciones firmadas con la misma.

## Desarrollo

```
./gradlew :core:test                # motor de ajuste, análisis de postura, dolores y versiones
./gradlew :app:testDebugUnitTest    # abre cada pantalla y deja capturas en app/build/capturas
./gradlew :app:assembleDebug
```

- `core/`: Kotlin puro, sin Android. `FitEngine` calcula la posición y `PoseAnalyzer` convierte los puntos del cuerpo en ángulos y correcciones.
- `core/src/main/resources/bicis.json`: catálogo de bicis. Cada modelo lleva la página de donde salen sus medidas, y las pruebas comprueban que sean coherentes. Para añadir una bici basta con copiar un bloque.
- `app/`: interfaz en Compose, cámara, red neuronal y actualización.

Los rangos y sus fuentes están en `core/src/main/kotlin/com/biocycling/core/Sources.kt`, y la app los enlaza en "Cómo funciona".

## Licencias de terceros

Modelos y biblioteca MediaPipe (Apache 2.0). Tipografías Fredoka y Nunito (SIL Open Font License).
