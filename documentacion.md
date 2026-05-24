# Documentación Técnica del Proyecto Music (Android/Kotlin)

Este documento detalla la arquitectura, funciones y las decisiones técnicas tomadas para garantizar el rendimiento, bajo consumo de batería y la mejor experiencia de usuario en este reproductor de música Android centrado en Hi-Res (FLAC).

---

## 1. Arquitectura Base y Reproducción en Segundo Plano
**Qué hace:** La aplicación utiliza `Media3` de Google (específicamente `ExoPlayer` y `MediaSessionService`). 
**Por qué lo hace:** Los reproductores antiguos usaban componentes obsoletos. `Media3` es el estándar moderno de Android que asegura que la música no se corte cuando la app se envía a segundo plano, cuando apagas la pantalla o cuando abres otra app pesada. Al ser un "Servicio" (`PlaybackService`), el sistema operativo le otorga prioridad máxima.

## 2. Escáner de Archivos Locales (MediaStore)
**Qué hace:** `MediaStoreScanner` usa la base de datos interna de Android para indexar canciones en formato FLAC en fracciones de segundo.
**Por qué lo hace:** Podríamos haber hecho que la app escaneara carpeta por carpeta en la memoria del teléfono de manera manual, pero esto gastaría batería y tomaría minutos en completarse si tienes miles de canciones. Usar `MediaStore` permite que Android haga el trabajo pesado y la app solo "lea" los resultados de inmediato.

## 3. Transiciones Inteligentes (Crossfade)
**Qué hace:** `PlaybackService` se encarga de difuminar el audio (bajar el volumen suavemente al final de una canción y subirlo en la siguiente) basándose en una duración seleccionable (ej. 3 a 12 segundos).
**Por qué lo hace de forma "Inteligente":** La forma novata de hacer esto es preguntarle al teléfono cada 200 milisegundos *"¿Ya terminó la canción?"*, lo que mantiene al procesador despierto. Nuestra solución usa **cálculos matemáticos**: al iniciar una canción, calcula matemáticamente el momento exacto del crossfade y duerme el "hilo" de procesamiento de la app (`delay()`) por minutos enteros, despertando a la CPU justo 1 segundo antes de la transición. El ahorro de batería es extremo.

## 4. Motor de Letras Sincronizadas (.LRC)
**Qué hace:** La aplicación descarga archivos en formato LRC desde una API y los guarda localmente. El parser (`LyricsParser`) divide el archivo en bloques de [Tiempo] y [Texto]. 
**Por qué lo hace:** 
1. **Guardado Local (`LyricsRepository`):** Descargamos las letras una sola vez. Al guardarlas en los archivos del celular, ahorramos uso de datos móviles (Internet) y aceleramos la carga al 100%.
2. **Sincronización:** El `LyricsView` usa una `LazyColumn` que se alinea automáticamente haciendo scroll hacia el texto actual.

## 5. Optimizaciones de Interfaz y Gráficos (Compose)
**Qué hace:** La UI (User Interface) está construida en **Jetpack Compose**.
**Por qué se optimizó:** La pantalla de reproducción (`PlayerScreen`) tiene efectos pesados como la carátula con desenfoque de fondo (`blur`). Las letras sincronizadas cambian su posición 10 veces por segundo. Si vinculábamos el reloj a la pantalla entera, el teléfono se iba a sobrecalentar redibujando gráficos 10 veces por segundo.
**Solución:** Aislamos el estado de tiempo (`currentPosition`) exclusivamente dentro del código de las letras. Así, el motor gráfico redibuja las letras a gran velocidad, pero la carátula y el fondo se quedan completamente congelados y sin consumir recursos de video.

## 6. Detección de Dispositivo Pasiva (Bluetooth)
**Qué hace:** En la parte inferior, la pantalla muestra dónde está sonando la música ("Teléfono" o "Auriculares").
**Por qué lo hace así:** Evitamos un bucle de comprobación constante ("Polling"). Usamos un `MediaRouter.SimpleCallback`, que actúa como un vigilante pasivo. La aplicación no hace nada ni gasta batería verificando la red; en su lugar, se queda dormida y es el propio Sistema Operativo (Android) el que le "avisa" de manera reactiva cuando conectas un dispositivo Bluetooth.

## 7. Rediseño Dinámico de Layout (Apple Music Style)
**Qué hace:** Usamos un componente llamado `AnimatedContent`. Si el usuario no tiene las letras activadas, la carátula ocupa el centro. Si activa las letras, la carátula se contrae y se anida con el título, cediendo la pantalla completa al texto.
**Por qué lo hace:** Brinda una experiencia de usuario (UX) premium. En lugar de crear una pantalla separada que interrumpa la navegación, `AnimatedContent` transiciona los estados haciendo que la aplicación se sienta nativa, veloz y moderna.
