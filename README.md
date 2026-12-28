# Gestor de inventario

Aplicación de escritorio para controlar el inventario de pequeñas y medianas empresas (pymes): productos con categoría y proveedor, un historial de movimientos (entradas, salidas y ajustes) que mantiene el stock, alertas de stock bajo, e inicio de sesión con roles y gestión de usuarios.

> **Estado:** en desarrollo. Ver [Hoja de ruta](#hoja-de-ruta).

![Inicio de sesión](docs/capturas/login.png)
![Movimientos con kardex](docs/capturas/movimientos.png)
![Gestión de usuarios](docs/capturas/usuarios.png)

## Tecnologías

- **Java 21** y **JavaFX 21** (interfaz gráfica)
- **SQLite** con sqlite-jdbc
- **Maven**
- **BCrypt** (at.favre.lib) para las contraseñas
- **ZXing core 3.6.0** (com.google.zxing) para el código QR del doble factor
- **OpenPDF 3.0.8** (com.github.librepdf, MPL 2.0) para los reportes PDF, con la fuente **Liberation Sans** incrustada (SIL OFL 1.1)

## Funcionalidades

- **Catálogo:** categorías, proveedores (con teléfono opcional) y productos con precio y stock mínimo.
- **Nombres sin duplicados:** "Lácteos", "LACTEOS" y "lacteos" se consideran el mismo nombre. Se guarda una clave normalizada (sin mayúsculas, tildes ni espacios de más) con un índice único, conservando la ñ como letra propia ("Peña" ≠ "Pena").
- **Movimientos de stock:** entradas, salidas y ajustes por conteo físico. El stock solo cambia a través de movimientos.
- **Kardex:** cada movimiento guarda el stock anterior y el resultante.
- **Alertas de stock bajo:** filas resaltadas y contador en la pantalla de productos; resumen en vivo antes de registrar un movimiento.
- **Búsqueda y filtros:** buscadores en los desplegables y filtros en las tablas que no distinguen mayúsculas ni tildes ("cafe" encuentra "Café"). Productos por nombre, categoría o solo los de stock bajo; movimientos por rango de fechas, producto y tipo.
- **Exportación a CSV (solo ADMIN):** las tablas de productos y movimientos se exportan con sus filtros, listas para abrir en Excel.
- **Reportes PDF (solo ADMIN):** stock actual, stock bajo y movimientos por rango de fechas, con fecha de emisión, quién lo generó, filtros y "Página X de Y". La fuente va incrustada (Liberation Sans, Unicode), así que se ven bien ẽ ĩ ũ ỹ g̃ y ₲; un carácter que la fuente no tenga aparece como "?" y se avisa. El archivo se escribe en un temporal y se renombra: nunca queda un PDF a medias. Cada reporte queda en la auditoría.
- **Usuarios y roles:** inicio de sesión, roles ADMIN y VENDEDOR, gestión de usuarios (crear, cambiar rol, fecha de vencimiento, desactivar y restablecer contraseña), cambio de la propia contraseña y cierre de sesión.
- **Parámetros de seguridad (ADMIN):** política de contraseñas, minutos de inactividad antes de cerrar la sesión y cada cuánto se archivan los registros.
- **Doble factor para administradores:** además de la contraseña, un código de 6 dígitos de una app de autenticación (Google Authenticator, Aegis, Microsoft Authenticator...) y 10 códigos de recuperación de un solo uso.
- **Auditoría (ADMIN):** quién cambió qué y cuándo (usuarios, contraseñas, parámetros, catálogo, precios, copias, exportaciones y sesiones), con el valor anterior y el nuevo, y los intentos de inicio de sesión. Se filtra por fecha, usuario y acción.

## Decisiones de diseño

### Arquitectura por capas (MVC)

```
com.inventario
├── modelo        Entidades, reglas de validación y permisos
├── dao           Acceso a datos (SQL)
├── vista         Pantallas JavaFX, sin lógica de datos
├── controlador   Conecta cada vista con sus DAO
└── util          Validaciones y manejo de contraseñas
```

Regla de dependencias: la vista conoce al modelo pero nunca a los DAO; el controlador conoce vista, DAO y modelo; el DAO conoce al modelo.

### Integridad de los datos

- Todo el SQL usa `PreparedStatement`.
- Las operaciones que tocan varias tablas usan una sola transacción con `commit` y `rollback`.
- **Salidas:** `UPDATE ... WHERE stock_actual >= ? RETURNING stock_actual`. La base rechaza una salida sin stock suficiente, y el stock resultante se obtiene en la misma sentencia que lo modifica.
- **Ajustes:** se informa el stock contado y la diferencia se calcula dentro de la transacción, con bloqueo optimista (`WHERE stock_actual = ?`) para detectar si el stock cambió mientras se contaba.
- **Topes:** cada movimiento admite hasta 1.000.000 unidades y el stock total no puede superar 1.000.000.000, para que nunca se desborde un entero.
- **Migraciones:** al iniciar, la aplicación agrega las columnas que falten (`ALTER TABLE`) para actualizar bases existentes sin perder datos.

El kardex se puede auditar con una consulta. Si devuelve filas, hay movimientos inconsistentes:

```sql
SELECT * FROM movimientos
WHERE stock_resultante - stock_anterior <>
      CASE tipo WHEN 'SALIDA' THEN -cantidad ELSE cantidad END;
```

### Seguridad

- **Contraseñas con BCrypt** (costo 12): se guarda solo un hash lento con sal aleatoria, nunca la contraseña.
- **Sin credenciales por defecto:** el primer administrador se crea en la primera ejecución; no existe un `admin/admin`.
- **Login sin filtraciones:** el mismo mensaje y el mismo tiempo de respuesta para todos los fallos, así no se puede saber qué usuarios existen.
- **Reglas de contraseña según NIST SP 800-63B-4:** por defecto, mínimo 15 caracteres y sin exigir tipos de caracteres; máximo 72 bytes por el límite de BCrypt. Se rechazan las contraseñas muy comunes (lista incluida en la app), las que contienen el nombre de usuario o "inventario" y las de un solo carácter repetido, explicando el motivo.
- **Política configurable:** en la pestaña Parámetros el ADMIN puede subir el mínimo (de 8 a 64) y exigir mayúsculas, minúsculas, números o símbolos. Vale para las contraseñas que se elijan desde ese momento.
- **Vencimiento de cuentas:** el ADMIN puede poner una fecha de vencimiento a cualquier cuenta. Al pasar esa fecha la cuenta se desactiva hasta que un ADMIN la renueve. Siempre queda al menos un ADMIN activo y sin vencimiento.
- **Cierre por inactividad:** sin usar el teclado ni el ratón durante el tiempo configurado (15 minutos por defecto), la sesión se cierra, se cierran los diálogos abiertos y se vuelve al inicio de sesión.
- **Bloqueo creciente con tope:** cada 5 intentos fallidos seguidos la cuenta se bloquea 5, 15 y después 60 minutos; otro ADMIN puede quitar el bloqueo antes (auditado). A los 100 fallos seguidos (NIST SP 800-63B-4 §3.2.2) queda bloqueada hasta que otro ADMIN la desbloquee. Cuentan las contraseñas y los códigos equivocados, también la contraseña pedida con la sesión abierta (si bloquea la cuenta, se cierra la sesión); la contraseña correcta no reinicia el contador hasta que se completa el segundo paso.
- **Doble factor (TOTP) obligatorio para ADMIN:** RFC 6238 (HMAC-SHA1, 6 dígitos, 30 segundos, ±1 intervalo) implementado con `javax.crypto` y probado con los vectores oficiales de los RFC 4226 y 6238. Un código no se acepta dos veces. La clave se muestra una sola vez (como código QR, generado con ZXing y dibujado en memoria, y como texto) y solo se guarda después de comprobar un código generado con ella.
  - **Códigos de recuperación:** 10 de un solo uso, de 20 caracteres (4 de prefijo y 16 secretos: 80 bits, NIST SP 800-63B-4 pide al menos 64), guardados con BCrypt. El prefijo identifica la fila, así se comprueba un solo hash (~0,3 s) y no diez (~3,3 s).
  - **Clave TOTP sin cifrar en la base, a propósito:** NIST SP 800-63B-4 §3.1.5.2 pide proteger la clave con control de acceso (la base tiene permisos `600`), y RFC 6238 §5.1 solo recomienda cifrarla con hardware resistente a manipulación, que una app de escritorio no tiene. Cifrarla con una clave guardada en la misma PC no agregaría protección. Por eso las copias de seguridad contienen las claves: hay que guardarlas en un lugar seguro.
  - **HMAC-SHA1:** es el algoritmo por defecto del RFC 6238 y el único que aceptan todas las apps. NIST SP 800-131A Rev. 2 lo permite; el borrador de la Rev. 3 lo marca como obsoleto hasta 2030.
- **Registro de accesos:** quedan registrados los inicios de sesión completos y los intentos rechazados, nunca con la contraseña. Si un ADMIN pone bien la contraseña pero no llega a escribir el código, eso no queda registrado. Si no se puede registrar, no se entra.
- **Control de acceso por rol:** los permisos se definen en un solo lugar (`Usuario`) y se comprueban en los controladores, no solo ocultando botones. Las pantallas sin permiso ni siquiera se crean.
- **Cambio obligatorio:** cuando un administrador crea o restablece una contraseña, el usuario debe cambiarla en su siguiente inicio de sesión.
- **Cambio de la propia contraseña:** exige la contraseña actual.
- **Nada secreto en la auditoría:** solo queda que el doble factor se activó, se reinició o que se usó un código de recuperación (y cuántos quedan), nunca la clave ni los códigos.
- **Borrado seguro:** SQLite sobrescribe con ceros lo que se borra o reemplaza en la base (por ejemplo, hashes de contraseñas anteriores). Las copias de seguridad, en cambio, conservan los datos tal como estaban al copiarse, incluidos los hashes anteriores y lo que después se borró. Guárdalas en un medio cifrado o bajo llave.
- **El hash no sale de la capa de datos:** el modelo `Usuario` no lo contiene.
- **Base en una carpeta privada:** la base se guarda en la carpeta de datos del usuario. En Linux esa carpeta queda con permisos `700` y la base con `600`, así que otras cuentas de la misma PC no pueden abrirla.
- **Copias de seguridad:** se hace una copia automática al iniciar (se guardan las últimas 10) y el administrador puede guardar una copia donde quiera. Se usa `VACUUM INTO`, que produce una copia consistente aunque la base esté en uso.
- **Auditoría en la misma transacción:** cada cambio y su registro se guardan juntos; si no se puede auditar, el cambio no se hace. Nunca se guardan contraseñas ni hashes, solo que se cambiaron.
- **Auditoría sin modificaciones:** triggers de SQLite rechazan cualquier `UPDATE` sobre la tabla y cualquier `DELETE` fuera del archivado. (Protege de errores y de la propia app; quien edite el archivo con otra herramienta puede quitar los triggers, ver el alcance más abajo.)
- **Archivado de registros:** al iniciar, la auditoría y los intentos de acceso de periodos ya cerrados (diario, semanal o mensual; mensual por defecto) pasan a un CSV en `archivo/`. El orden es escribir, releer y comparar el archivo, y recién entonces borrar de la base exactamente esas filas. La SHA-256 de cada archivo queda en la auditoría, para detectar si se modificó después. Los archivos nunca se borran solos.
- **Registro de errores:** los errores inesperados quedan en un archivo con rotación por tamaño, nunca con contraseñas. Es para diagnosticar fallos; el registro de auditoría es la tabla de auditoría.

**Alcance (modelo de amenazas):** el login protege los flujos de la aplicación. Quien tenga acceso directo al archivo `inventario.db` puede leerlo o modificarlo con otras herramientas; protegerlo por completo requeriría una arquitectura cliente-servidor.

## Cómo ejecutarlo

Requisito: JDK 21. Maven no hace falta: el proyecto trae `mvnw`, que descarga la versión correcta la primera vez (necesita internet).

```bash
git clone <url-del-repositorio>
cd inventario-app
./mvnw clean javafx:run
```

En Windows, el último comando es `.\mvnw.cmd clean javafx:run`.

En la primera ejecución, la aplicación pide crear la cuenta de administrador.

Para usar la aplicación (cuentas, roles, vencimientos, doble factor, parámetros de seguridad y auditoría), ver la
[guía de usuario](docs/guia-de-usuario.md).

### Dónde se guardan los datos

| Sistema | Carpeta |
|---|---|
| Linux | `~/.local/share/inventario-app/` (o `$XDG_DATA_HOME/inventario-app/`) |
| Windows | `%APPDATA%\inventario-app\` |
| macOS | `~/Library/Application Support/inventario-app/` |

Dentro de esa carpeta:

- `inventario.db`: la base de datos.
- `copias/`: las copias automáticas, una por cada inicio. Se guardan las últimas 10.
- `logs/`: el registro de errores (`inventario-0.log` es el más reciente; rota cada 1 MB y guarda hasta 5 archivos).
- `archivo/`: la auditoría y los intentos de acceso ya archivados, en CSV (`auditoria-hasta-AAAA-MM-DD-....csv`). **Las copias de seguridad no los incluyen:** respáldala aparte.

Si existe un `inventario.db` en la carpeta desde donde se ejecuta la app (de versiones anteriores) y la carpeta de datos todavía no tiene base, se copia una sola vez. El archivo original no se modifica.

**Precios en guaraníes enteros:** desde la versión que pasó el precio a enteros, se guarda sin decimales (al escribirlo, el punto separa los miles: `12.500`). Una base anterior se convierte sola al abrirla, redondeando los decimales (de ,50 para arriba se sube) y avisando qué productos cambiaron. La conversión es en un solo sentido; antes de hacerla se guarda `copias/antes-precio-enteros.db`, que no se borra con la rotación.

**Restaurar una copia:**

1. Cerrar la aplicación.
2. Mover juntos a otra carpeta `inventario.db` y, si existe, `inventario.db-journal`, sin borrarlos ni cambiarles el nombre.
3. **Copiar** (no mover) la copia elegida a la carpeta de datos, con el nombre `inventario.db`.
4. Abrir la aplicación.

El `-journal` pertenece solo a la base con la que se creó: si queda junto a la copia, SQLite puede aplicarle esos cambios y dañarla ([sqlite.org/howtocorrupt.html](https://sqlite.org/howtocorrupt.html), sección 1.4).

## Hoja de ruta

- [x] Catálogo de categorías, proveedores y productos
- [x] Movimientos con transacciones y kardex
- [x] Inicio de sesión con BCrypt
- [x] Roles ADMIN y VENDEDOR
- [x] Bloqueo temporal tras intentos fallidos
- [x] Gestión de usuarios
- [x] Auditoría de acciones de administrador
- [x] Doble factor (TOTP) para administradores
- [x] Búsqueda y filtros
- [x] Exportación a CSV (compatible con Excel)
- [x] Reportes en PDF
- [x] Registro de errores y copias de seguridad
- [x] Pruebas con JUnit
- [ ] Instaladores para Linux y Windows

## Licencia

Este proyecto se distribuye bajo la licencia [Apache 2.0](LICENSE). Los avisos de los componentes de terceros (JavaFX, sqlite-jdbc, BCrypt, Bytes, ZXing, OpenPDF y la fuente Liberation Sans) están en [NOTICE](NOTICE); el texto completo de la licencia de la fuente (SIL OFL 1.1) está en [licencias/OFL-1.1-LiberationSans.txt](licencias/OFL-1.1-LiberationSans.txt).
