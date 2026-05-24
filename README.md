# Music App

Una aplicación de reproducción de música para Android moderna, rápida y optimizada. Construida utilizando **Kotlin**, **Jetpack Compose** y **Media3 (ExoPlayer)**, enfocada en brindar una experiencia fluida, eficiente y con acabados visuales de primer nivel (estilo Apple Music).

## Características Principales

*   **Interfaz Moderna con Compose:** UI completamente declarativa y reactiva con Jetpack Compose.
*   **Letras Sincronizadas:**
    *   Soporte para formato `.lrc`.
    *   Diseño inmersivo estilo Apple Music (alineado a la izquierda, fuentes destacadas).
    *   **Brechas Instrumentales:** Detección automática de pausas instrumentales mostrando animaciones fluidas mientras no hay voz.
*   **Reproducción en Segundo Plano:** Uso de `MediaSessionService` para mantener la música sonando con controles ricos en las notificaciones.
*   **Soporte Hi-Res:** Indicador dorado de alta resolución "Hi-Res" para los audiófilos.
*   **Controles Integrados:** Botones en las notificaciones para favoritos, bucle (repetir una o todas) y modo aleatorio.
*   **Optimización de Batería:** Reglas de ProGuard configuradas y ciclos de vida administrados correctamente para reducir el drenaje de batería.
*   **Navegación Eficiente:** Biblioteca de música rápida con `FastScroll` alfabético utilizando `LazyColumn` optimizado.

## Tecnologías Utilizadas

*   **Lenguaje:** [Kotlin](https://kotlinlang.org/)
*   **Interfaz de Usuario:** [Jetpack Compose](https://developer.android.com/jetpack/compose)
*   **Reproductor:** [AndroidX Media3 / ExoPlayer](https://developer.android.com/media/media3)
*   **Carga de Imágenes:** [Coil](https://coil-kt.github.io/coil/)
*   **Lectura de Metadatos:** JAudiotagger

## Requisitos

*   Android Studio Ladybug (o superior recomendado)
*   Dispositivo físico o emulador con Android 8.0 (API 26) o superior.

## Instalación y Ejecución

1.  Clona o descarga el repositorio localmente.
2.  Abre el proyecto en **Android Studio**.
3.  Espera a que Gradle sincronice las dependencias.
4.  Haz clic en **Run 'app'** para instalar en un dispositivo o emulador.

## Notas Adicionales

*   Asegúrate de otorgar los permisos de almacenamiento a la aplicación (lectura de audio) para poder cargar las canciones de la memoria local en la biblioteca.
