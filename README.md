# MiVPN Android — `projetVPN`

Proyecto Android Kotlin independiente para el cliente MiVPN. Este repositorio es nuevo y se mantiene separado de los proyectos VPN anteriores. El ZIP original y el paquete íntegro de instrucciones aportados por el usuario se conservan como archivos fuente en la rama principal. La app implementa en Kotlin el protocolo de prueba del servidor; no copia el bot ni modifica el código del servidor original.

## Estado importante

La aplicación incluye interfaz, almacenamiento privado de `device_code` y `BASE_URL`, consulta a `GET /v1/link-status`, `VpnService`, notificación foreground y revalidación cada 90 segundos. También incorpora una prueba del protocolo del servidor incluido: `HELLO/OK` seguido de `ping/ECHO`, usando el host/puerto configurados y `VPN_SECRET` guardado cifrado con Android Keystore. Esta prueba valida únicamente que el servidor demo responde; su protocolo devuelve `ECHO` y **no enruta tráfico IP**. El `TunnelEngine` sigue siendo un stub deliberado para evitar indicar una VPN activa sin transporte real.

## Requisitos y compilación

- Kotlin, `applicationId com.mivpn.client`, minSdk 23, compile/target SDK 34.
- ABIs configuradas: `armeabi-v7a` y `arm64-v8a`, APK universal y APKs separados.
- Java 17 y Android SDK Platform 34.

```bash
cd android
./gradlew assembleDebug
```

Las salidas esperadas están en `android/app/build/outputs/apk/debug/`: `app-armeabi-v7a-debug.apk`, `app-arm64-v8a-debug.apk` y `app-universal-debug.apk` (el sufijo exacto puede variar con la versión del plugin Android Gradle). No se ha generado ni firmado una APK en este entorno todavía. El workflow `.github/workflows/android-build.yml` compila en GitHub Actions cuando el código se publique/ejecute allí.

`BASE_URL` se cambia en **Ajustes del servidor** dentro de la aplicación y se guarda en `SharedPreferences` privado. Producción exige HTTPS con certificado válido. El enlace del bot de Telegram también se puede configurar en Ajustes.

## Estructura

- `android/app/src/main/java/com/mivpn/client/MainActivity.kt`: interfaz, flujo de autorización VPN y ajustes.
- `ApiClient.kt`: cliente HTTP y parser de `/v1/link-status`.
- `MiVpnService.kt`: `VpnService`, notificación, control de plan y red.
- `MvpnDemoProtocol.kt`: cliente Kotlin del framing `HELLO/OK` y `ECHO` del servidor de prueba.
- `DemoSecretStore.kt`: cifra el secreto de diagnóstico localmente con Android Keystore.
- `TunnelEngine.kt`: interfaz desacoplada y stub que bloquea una falsa indicación de conexión.
- `docs/`: contrato del backend, integración del core y checklist de validación.

## Alcance de publicación

No se mezclan fuentes de repositorios anteriores ni credenciales, PIN, tokens, teléfonos completos, llaves de firma o configuración de pagos. El trabajo se publica únicamente en `work/mivpn-android-scaffold` para ejecutar la prueba de GitHub Actions; no se fusiona ni modifica `main`.
