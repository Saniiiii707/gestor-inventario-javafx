# Modelo de amenazas

Paso 8, 2026-12-25. Sirve para decidir qué probar; los resultados están en
[pruebas-paso-8.md](pruebas-paso-8.md).

**Escenario:** una sola PC y una sola cuenta del sistema para todos. Quien usa esa cuenta puede
copiar o editar `inventario.db` con otro programa, y la app no lo puede impedir. Contra el robo del
equipo protege el cifrado del disco; contra la pérdida de datos, las copias de seguridad.

## Qué se protege

- Contraseñas, claves del doble factor y códigos de recuperación.
- Stock, precios e historial de movimientos.
- Auditoría y registro de accesos.
- Copias de seguridad y archivos exportados (CSV y PDF).

## Por dónde entran datos no confiables

| Entrada | Quién la controla |
|---|---|
| Formularios, filtros e inicio de sesión | Cualquiera frente a la PC. Lo que escribe un VENDEDOR lo exporta después un ADMIN |
| Rutas de los diálogos "Guardar como" | El ADMIN |
| `inventario.db` y la carpeta de datos | Quien use la cuenta del sistema |
| Reloj de la PC | Quien pueda cambiar la hora del sistema |
| Dependencias y plugins de Maven | Terceros |

## STRIDE

| Amenaza | Ejemplo | Qué la frena | Dónde | Qué queda |
|---|---|---|---|---|
| Suplantación | Adivinar la contraseña o el código | BCrypt, bloqueo creciente con tope de 100 fallos, doble factor para ADMIN, cierre por inactividad | `UsuarioDAO`, `Totp`, `VigilanteInactividad` | Quien conoce una contraseña temporal puede entrar primero (avisado en la guía) |
| Alteración | Inyección SQL, valores fuera de rango | Consultas con parámetros, validación en el modelo, `CHECK`, transacciones | `dao/`, `modelo/`, `Database` | Editar la base por fuera de la app |
| Alteración | Nombre que se ve distinto de lo que es (U+202E) | Se rechazan los caracteres de control, los de formato y los separadores de línea y párrafo | `Validaciones` | Otros que no se ven o parecen un espacio (U+3164, U+2800, U+00A0 y los demás espacios de Unicode) se aceptan; letras de otros alfabetos que se parecen; los datos guardados antes |
| Alteración | Base preparada con vistas o triggers peligrosos | `trusted_schema=OFF` en cada conexión | `Database.proteger` | Las fallas de SQLite sin corregir ([dependencias.md](dependencias.md)) |
| Alteración | Fórmula escondida en un CSV | Comillas y apóstrofo, también después de un separador | `Csv` | Abrirlo con espacio o dos puntos como separador |
| Repudio | "Yo no cambié ese precio" | Auditoría en la misma transacción, triggers, archivado con SHA-256 | `AuditoriaDAO`, `ArchivoRegistros` | Editar la base por fuera; cambiar la hora de la PC cambia la fecha guardada |
| Fuga de datos | Un error que muestra SQL o rutas | Mensajes genéricos, registro sin secretos, permisos `700` y `600`, exportar solo ADMIN | `Mensajes`, `Registro`, `RutasApp` | La clave del doble factor va sin cifrar en la base |
| Denegación | Bloquear a propósito la cuenta del ADMIN | Bloqueos de 60 minutos como máximo y Desbloquear por otro ADMIN | `UsuarioDAO` | Con un solo ADMIN no hay quien desbloquee |
| Denegación | Textos enormes | Largo máximo en los campos que se guardan y en los de búsqueda | `Validaciones`, `modelo/`, `CampoBusqueda` | Nada conocido |
| Más privilegios | Un VENDEDOR usa una función de ADMIN | La pestaña o el botón no aparecen y el controlador vuelve a comprobar el rol | `Usuario.puede...`, `controlador/` | Los DAO no comprueban el rol: aceptado, es un solo proceso. Un cambio de rol vale desde el próximo inicio de sesión |

## Riesgo aceptado: reloj atrasado

Si alguien atrasa la hora de la PC, una cuenta con vencimiento que siga activa se puede usar después de
su fecha. Se acepta (2026-12-25) por estos motivos:

- La app no usa la red: la única hora que conoce es la de la PC.
- Cambiar la hora suele pedir permisos de administrador del sistema.
- Igual hacen falta la contraseña de esa cuenta y, si es ADMIN, su doble factor.
- Una cuenta que la app ya desactivó por vencida no vuelve a activarse al atrasar el reloj.
- Para cortar el acceso en el momento, un ADMIN puede desactivar la cuenta; eso no depende de la hora.

## No aplica

| Tema | Motivo |
|---|---|
| Cookies, CORS, CSRF, cabeceras y XSS | No hay navegador ni servidor web |
| HTTPS y peticiones a otros servidores (SSRF) | La app no usa la red |
| Subida de archivos | La app no recibe archivos |
| Riesgos de modelos de IA | La app no llama a ninguno |
