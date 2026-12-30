# Contrato de API de MiVPN

## Endpoint de estado

La aplicación solicita por HTTPS:

```text
GET {BASE_URL}/v1/link-status?device_code={URL-encoded-code}
Accept: application/json
Cache-Control: no-store
```

Ejemplo de estado activo (valores ilustrativos, no credenciales):

```json
{
  "linked": true,
  "active": true,
  "phone": "5350000000",
  "plan": "p30",
  "expires_at": 1801235518,
  "remaining_sec": 2594060
}
```

Ejemplo no vinculado/vencido:

```json
{
  "linked": false,
  "active": false
}
```

Campos esperados por el cliente: `linked` y `active` booleanos; `phone`, `plan`, `expires_at` y `remaining_sec` opcionales según estado. `expires_at` es Unix epoch en segundos. La app usa `remaining_sec` para mostrar días/horas/minutos y bloquea el inicio si el vínculo, el plan o el tiempo restante no son válidos. Mientras la sesión exista, revalida cada 90 segundos; una respuesta válida indicando inactividad o expiración causa cierre. Ante un fallo temporal de red, conserva la sesión sin extenderla localmente y vuelve a consultar en 90 segundos.

## Transporte y protección

- Solo se acepta HTTPS con certificado TLS válido; HTTP se rechaza también en pruebas. La app no desactiva la validación del certificado.
- `device_code` se restringe a caracteres alfanuméricos, guion y guion bajo, y se codifica para URL.
- Las consultas tienen timeout de conexión y lectura de 9 segundos. Errores de HTTP, timeout y JSON malformado se manejan sin cerrar la app.
- La app no contiene credenciales del backend ni valores de pago. No se implementa aprobación de comprobantes o ventas desde el APK.

## Configuración del servicio de túnel

El contrato original de `/v1/link-status` no incluye host/puerto del servidor. Para **la prueba demo** se configuran manualmente en la APK el host y puerto TCP del proceso `vpn_core.py`; el secreto compartido `VPN_SECRET` se introduce localmente y se cifra con Android Keystore. El cliente comprueba primero el estado del plan y luego hace `HELLO/OK` y un ping/ECHO. El proceso demo no valida por sí mismo que el dispositivo esté vinculado ni tenga plan.

La prueba no enruta IP ni transporta tráfico de las demás aplicaciones. Su framing HMAC+XOR es solo para desarrollo; al usar TCP sin TLS no debe considerarse un túnel seguro ni emplearse con información sensible. Para producción se requiere un protocolo estándar, autenticación por dispositivo y un componente de servidor que enrute los paquetes del TUN.

## Planes incluidos en las instrucciones (referencia, no checkout)

| Clave | Días | Precio de referencia |
|---|---:|---:|
| `p5` | 5 | 400 CUP |
| `p10` | 10 | 700 CUP |
| `p15` | 15 | 1000 CUP |
| `p20` | 20 | 1300 CUP |
| `p30` | 30 | 2000 CUP |

La compra y aprobación se realizan en el bot y backend existentes, fuera del alcance de esta app cliente. Estos precios provienen del ZIP de instrucciones del nuevo proyecto y no modifican ni migran planes de sistemas anteriores.
