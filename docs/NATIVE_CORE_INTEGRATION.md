# Integración pendiente del core VPN nativo

## Estado presente

`TunnelEngine` define el contrato solicitado, y `StubTunnelEngine` devuelve `false` deliberadamente. El servicio valida el plan y puede preparar la interfaz TUN de Android, pero cancela y muestra un error explícito porque no se incluyó un core de transporte. **No existe túnel IP real en este scaffold; crear un descriptor TUN no basta para transportar tráfico.**

La app sí incluye `MvpnDemoProtocol`, una implementación Kotlin del protocolo de prueba del servidor del ZIP: saludo `HELLO:<device_code>`, respuesta `OK:<device_code>` y una prueba `ping/ECHO`. El botón de prueba consulta primero que el plan esté activo y luego valida el handshake y el eco. No se empaqueta Python. El resultado de esa prueba significa **“servidor demo alcanzable y protocolo compatible”**, nunca “VPN conectada”. El servidor no reenvía paquetes IP y el bot/servidor demo no instala por sí mismo una interfaz de red enrutable.

El secreto de test se introduce localmente en Ajustes y se cifra en reposo con Android Keystore; no se incluye en el APK ni en el código fuente. Aun así, el protocolo original usa una construcción criptográfica de prueba (HMAC más XOR) sobre TCP y no debe transportar información sensible ni considerarse seguridad de producción.

## Ubicación de binarios

Al recibir y aprobar el core para ambas arquitecturas, sus bibliotecas se ubicarán en:

```text
android/app/src/main/jniLibs/armeabi-v7a/lib<core>.so
android/app/src/main/jniLibs/arm64-v8a/lib<core>.so
```

La estructura de directorios existe como destino previsto; no contiene bibliotecas nativas actualmente. Verificar procedencia, licencia, hash, arquitectura y cadena de compilación de los binarios antes de incorporarlos.

## Sustitución del stub

Crear la implementación JNI concreta de `TunnelEngine` y sustituir `StubTunnelEngine` en `MiVpnService`. El puente nativo debe:

1. cargar la biblioteca solo cuando exista para la ABI del dispositivo;
2. recibir el descriptor TUN y los parámetros autenticados del endpoint;
3. procesar paquetes IP bidireccionalmente sin bloquear el hilo principal;
4. proporcionar `stop()` idempotente y `isRunning()` veraz;
5. cerrar sockets, hilos y recursos al detenerse o ante `onRevoke()`;
6. manejar reconexión al cambiar Wi-Fi/datos y proteger las claves de sesión;
7. probar filtraciones de DNS/IP, expiración, revocación, reconexión y carga sostenida.

La API descrita por el ZIP no define un endpoint ni un protocolo del túnel; no se debe completar esa información inventando parámetros. El backend/core debe entregar un contrato de integración seguro antes de reemplazar el stub.

## Criterio de aceptación

Solo se podrá marcar la VPN como conectada y declarar la app funcional cuando el motor informe estado real de ejecución y pruebas de extremo a extremo confirmen que el tráfico se enruta por el túnel. Mientras falte cualquiera de esos requisitos, conservar el estado de error explícito y no mostrar “Conectado”.
