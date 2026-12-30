# Checklist de validación MiVPN

## Build y compatibilidad

- [ ] Ejecutar `cd android && ./gradlew assembleDebug` en GitHub Actions con Java 17 y Android SDK 34.
- [ ] Confirmar `applicationId=com.mivpn.client`, minSdk 23, compileSdk/targetSdk 34.
- [ ] Confirmar `abiFilters` ARM32/ARM64 y APKs split/universal en los artefactos del workflow.
- [ ] Instalar y abrir en dispositivo/emulador Android 6+; verificar API 26+ canal de notificación, Android 13+ permiso de notificaciones y foreground service.
- [x] No se empaqueta Python.

## API y pantalla

- [ ] Probar BASE_URL HTTPS válido, código correcto, `linked=false`, `active=false`, `remaining_sec=0` y campos opcionales ausentes.
- [ ] Probar timeout, sin internet, HTTP 4xx/5xx, JSON malformado y certificados inválidos; confirmar que no hay crash.
- [ ] Confirmar guardado privado de código y URL, visualización de teléfono/plan/restante, diálogo de ajustes y apertura del enlace Telegram configurable.
- [ ] Verificar que el código se codifica como query string y que HTTP remoto se rechaza.
- [ ] En Android, configurar host/puerto y secreto de prueba; confirmar que el secreto se conserva cifrado y nunca aparece en logs.
- [x] Probar el código Python original en loopback: handshake `OK:tg-test-device` y respuestas `ECHO:ping-1..3`.
- [ ] Probar desde la APK `MvpnDemoProtocol`: link-status activo, handshake `HELLO/OK` y respuesta `ECHO` contra la VPS.

## Servicio y suscripción

- [ ] Confirmar `VpnService.prepare()` antes de iniciar el servicio.
- [ ] Confirmar notificación persistente durante la operación y retirada al detener.
- [ ] Confirmar que cada revalidación de 90 s corta al devolver `active=false`, `linked=false` o restante cero; fallo temporal debe reintentar sin extender localmente el plan.
- [ ] Probar `onRevoke()`, detener desde Ajustes del sistema y cambio Wi-Fi ↔ datos.
- [x] En ausencia de core, `StubTunnelEngine` debe fallar y la app no debe mostrar “Conectado”.
- [x] El diagnóstico de protocolo solo dice que el servidor demo responde; no se presenta como una VPN activa.

## Core y pruebas de campo (bloqueadas por componentes externos)

- [ ] Implementar y probar reenvío IP real desde el proceso servidor hacia la red y de vuelta al TUN; el servidor actual solo hace echo.
- [ ] Recibir core nativo/procedencia/licencia y binarios `.so` de `armeabi-v7a` y `arm64-v8a`, o un diseño alternativo de transporte seguro aprobado.
- [ ] Ejecutar pruebas de tráfico IP, DNS, expiración, reconexión y consumo sostenido con ambos ABI en dispositivos reales.
- [ ] Confirmar que el tráfico realmente circula por el túnel antes de declarar una APK funcional.

Los elementos sin marcar requieren entorno Android/dispositivos y/o core/API reales. La compilación no ha sido ejecutada en el Sandbox porque no hay Android SDK ni `adb` configurados; no se afirma que el build haya pasado.
