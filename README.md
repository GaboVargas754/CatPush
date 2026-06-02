# CatPush

Juego Android offline hecho con Kotlin y Jetpack Compose. La pantalla muestra un tablero colorido donde aparecen ratoncitos y moscas generados por codigo para que el jugador los aplaste tocandolos.

## Incluye

- Juego offline sin permisos de internet.
- Menu inicial separado del juego con selector de tiempo y sonido.
- Selector de tiempo de juego: 30 segundos, 1 minuto o ∞.
- Pantalla completa inmersiva para que el tablero ocupe toda la pantalla.
- Ratoncitos y moscas dibujados con `Canvas`, sin imagenes externas.
- Aparicion de un enemigo a la vez; al aplastarlo aparece el siguiente.
- Movimiento rapido con salida por bordes y reentrada desde otro lado.
- Animacion de salpicado al aplastar.
- Sonidos generados por codigo y reproducidos con `SoundPool`.
- Zumbido ambiental de mosca y chillido de raton en clips de 2 segundos que se repiten mientras el enemigo esta vivo.
- Puntaje, record, partidas y totales guardados en SQLite mediante Room.
- Ajuste de sonido guardado en SQLite.

## Como Ejecutar

1. Abre este directorio en Android Studio.
2. Usa JDK 17 para Gradle.
3. Deja que Android Studio sincronice las dependencias.
4. Ejecuta la configuracion `app` en un emulador o dispositivo Android.

Tambien puedes compilar desde terminal con:

```bash
./gradlew assembleDebug
```

## Version Inicial

La partida puede durar 30 segundos, 1 minuto o modo infinito. Los ratones dan 10 puntos y las moscas 15 puntos. Al finalizar, el resultado se guarda localmente en `catpush.db`.

## APK

El APK debug se genera en `app/build/outputs/apk/debug/app-debug.apk`.
