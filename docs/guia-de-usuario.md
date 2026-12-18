# Guía de usuario

Esta guía es para el dueño o el encargado del negocio que administra el Gestor de inventario.
Explica qué hace cada opción y por qué. Por ahora cubre las pestañas **Usuarios**,
**Parámetros** y **Auditoría**; se irá completando con el resto de la aplicación.

## Quién puede hacer qué

La aplicación tiene dos tipos de cuenta (roles):

- **Administrador:** puede hacer todo. Maneja el catálogo (productos, categorías y
  proveedores), registra ajustes de stock, crea y administra las cuentas, cambia los
  parámetros de seguridad, consulta la auditoría, exporta a CSV y guarda copias de seguridad.
- **Vendedor:** consulta los productos y registra entradas y salidas de mercadería. No ve
  las pestañas de administración ni los botones de exportar y de copia de seguridad.

Conviene que cada persona tenga su propia cuenta: así cada movimiento queda registrado con
el nombre de quien lo hizo.

## Iniciar y cerrar sesión

- Escribe tu usuario y tu contraseña y pulsa **Entrar**.
- Si te equivocas, la aplicación siempre dice "Usuario o contraseña incorrectos", sin aclarar
  cuál de los dos falló. Así nadie puede averiguar qué usuarios existen.
- Después de **5 intentos fallidos seguidos**, la cuenta queda bloqueada **5 minutos**. Pasado
  ese tiempo se puede volver a intentar. Ten en cuenta que cualquiera frente a la PC podría
  bloquear una cuenta a propósito equivocándose 5 veces; el bloqueo es temporal.
- Al terminar de trabajar, pulsa **Cerrar sesión**, sobre todo si otra persona va a usar la PC.

## Usuarios (solo administrador)

### Crear una cuenta

1. Escribe el nombre de usuario y elige el rol.
2. Si la cuenta es temporal (por ejemplo, un ayudante por la temporada), escribe la fecha de
   vencimiento (ver más abajo). Si la dejas vacía, la cuenta no vence.
3. Escribe una contraseña inicial y repítela. Debajo de los campos aparece lo que se exige.
4. Pulsa **Crear usuario**.

Dile la contraseña inicial a la persona **en persona**, no por mensaje. La primera vez que
entre, la aplicación le pedirá elegir una contraseña nueva que solo ella conozca.

### Fecha de vencimiento

Sirve para que una cuenta deje de funcionar sola en una fecha, sin tener que acordarse de
desactivarla.

- Escríbela como **dd/mm/aaaa**, por ejemplo `31/03/2027`. **Si el campo queda vacío, la
  cuenta no vence.**
- La cuenta funciona **hasta ese día inclusive**. Desde el día siguiente queda desactivada.
- No se puede poner una fecha que ya pasó.
- Para cambiarla o quitarla: elige la cuenta en la tabla, escribe la nueva fecha (o borra el
  campo) y pulsa **Guardar vencimiento**.
- La columna **Vence** muestra la fecha de cada cuenta, y **Estado** dice "Vencida" cuando
  ya pasó.

**Renovar una cuenta vencida:** primero cambia o borra la fecha y pulsa **Guardar
vencimiento**; después pulsa **Reactivar**. Si intentas reactivarla sin cambiar la fecha, la
aplicación te lo recuerda.

Para que el negocio nunca quede sin nadie que pueda administrar, **siempre tiene que haber al
menos un administrador activo y sin fecha de vencimiento**. Por eso la aplicación no deja
ponerle fecha, desactivar ni pasar a vendedor al último administrador que cumple esa
condición. Si quieres hacerlo, crea antes otro administrador sin vencimiento.

### Otras acciones

Elige la cuenta en la tabla y usa el botón correspondiente:

- **Cambiar rol:** de vendedor a administrador o al revés.
- **Restablecer contraseña:** para quien olvidó la suya. También desbloquea la cuenta. La
  persona tendrá que cambiarla al entrar.
- **Desactivar:** la persona ya no puede entrar, pero sus movimientos se conservan. Úsalo
  cuando alguien deja de trabajar en el negocio, en lugar de borrar la cuenta.
- **Reactivar:** vuelve a habilitar una cuenta desactivada.

No puedes modificar tu propia cuenta desde esta pestaña: pídeselo a otro administrador. Tu
contraseña la cambias con **Cambiar mi contraseña**, en la barra superior.

**Importante:** los cambios de una cuenta se aplican la próxima vez que esa persona inicie
sesión. Si desactivas una cuenta (o vence) mientras esa persona tiene la sesión abierta, la
sesión sigue hasta que la cierre o se cierre sola por inactividad. Si necesitas cortar el
acceso en el momento, cierra esa sesión en la PC.

## Parámetros (solo administrador)

### Contraseñas

Por defecto la aplicación sigue la guía de contraseñas del NIST (el instituto de normas de
Estados Unidos, versión SP 800-63B-4 de 2025), que es la referencia más usada:

- **Largo mínimo: 15 caracteres.** Lo que más protege una contraseña es el largo. La forma
  más fácil de llegar a 15 es una **frase**: `el perro de la vecina ladra` es mucho más
  segura que `P@ss1!` y más fácil de recordar. Se pueden usar espacios, tildes y la ñ.
- **Sin reglas de mayúsculas, números o símbolos.** Esas reglas hacen que la gente elija
  contraseñas previsibles (`Contraseña1!`) o las anote en un papel. Por eso empiezan
  apagadas. Si tu empresa o un cliente te exige usarlas, puedes activarlas con las casillas.
- **Contraseñas prohibidas:** siempre se rechazan las muy comunes (como `123456789`,
  `contraseña123` o `qwerty`) y la que es igual al nombre de usuario. La aplicación explica
  el motivo del rechazo.
- El largo mínimo se puede poner entre 8 y 64. No conviene bajarlo de 15.

**Cuándo valen los cambios:** desde el momento en que guardas, para toda contraseña nueva
(una cuenta nueva, un restablecimiento o un cambio de contraseña). Las contraseñas que ya
existen siguen funcionando; si quieres que todos cumplan la regla nueva, restablece sus
contraseñas.

### Cierre de sesión por inactividad

Si nadie usa el teclado ni el ratón durante los minutos indicados (15 por defecto, de 1 a
120), la sesión se cierra sola y se vuelve a la pantalla de inicio de sesión con un aviso.
Así, si alguien se olvida de cerrar la sesión, otra persona no puede usar su cuenta.

- Se cierran también las ventanas que hayan quedado abiertas. Una pregunta pendiente (por
  ejemplo, "¿Desactivar a…?") se toma como **Cancelar**.
- Lo que estaba escrito y no se guardó se pierde.
- Si se cierra mientras está abierta la ventana para elegir dónde guardar un archivo (copia
  de seguridad o CSV), el archivo no se guarda.
- **Cuándo vale el cambio:** desde el próximo inicio de sesión.

### Archivado de registros

La aplicación guarda dos registros: la **auditoría** (quién cambió qué) y los **accesos** (cada
intento de iniciar sesión). Para que la base no crezca sin fin, cada vez que se abre la
aplicación lo de los periodos ya terminados pasa a la carpeta `archivo/`:

- **Mensual** (por defecto): al abrirla en diciembre, pasa todo lo de noviembre y antes.
- **Semanal:** pasa lo de las semanas anteriores (la semana empieza el lunes).
- **Diaria:** pasa todo lo de días anteriores.

Lo archivado ya no aparece en la pestaña Auditoría, pero no se pierde: queda en archivos CSV
que se abren con Excel. La aplicación primero guarda el archivo, lo vuelve a leer para
comprobar que quedó bien y recién entonces lo borra de la base. **Esos archivos nunca se
borran solos.** Si algo falla, no se borra nada y se vuelve a intentar la próxima vez.

- **Cuándo vale el cambio:** la próxima vez que se abra la aplicación.

## Auditoría (solo administrador)

Muestra quién hizo cada cambio importante, cuándo, y cómo estaba antes y cómo quedó. Sirve
para aclarar dudas ("¿quién cambió este precio?") y para detectar usos indebidos.

Arriba se elige qué ver:

- **Auditoría:** cambios en cuentas (altas, roles, vencimientos, desactivaciones,
  contraseñas restablecidas o cambiadas), en los parámetros, en categorías, proveedores y
  productos (incluido cada cambio de precio, que aparece aparte), las copias de seguridad
  manuales, las exportaciones a CSV y los cierres de sesión (a mano o por inactividad).
  Cuando lo hace la propia aplicación (por ejemplo, desactivar una cuenta vencida o archivar
  registros) aparece como **Sistema**.
- **Accesos:** cada intento de inicio de sesión, con su resultado (correcto, contraseña
  incorrecta, bloqueo activado, cuenta bloqueada, cuenta inactiva, usuario inexistente). Varios intentos fallidos
  seguidos pueden indicar que alguien intenta adivinar una contraseña.

Se puede filtrar por fechas (**Desde** y **Hasta**, ambas incluidas), por usuario y por
acción, y pulsar **Buscar**. **Quitar filtros** vuelve a mostrar todo. Se muestran como
máximo las 5.000 filas más recientes; si hay más, acota las fechas.

**Las contraseñas nunca aparecen:** solo queda registrado que se cambiaron o restablecieron.

Nadie puede modificar ni borrar la auditoría desde la aplicación; solo se mueve a `archivo/`
con el archivado. En el registro del archivado queda una "huella" (SHA-256) de cada archivo,
que permite comprobar si alguien lo modificó después.

### Respaldar la carpeta archivo

La **copia de seguridad no incluye la carpeta `archivo/`**: guarda solo la base de datos.
Respalda esa carpeta aparte (por ejemplo, copiándola a un pendrive o a la nube una vez al
mes). Está dentro de la carpeta de datos de la aplicación:

- Windows: `%APPDATA%\inventario-app\archivo`
- Linux: `~/.local/share/inventario-app/archivo`

### Registro de errores

Aparte de la auditoría, la aplicación guarda un **registro de errores** en la carpeta `logs/`.
No es un registro de auditoría: sirve para que un técnico vea qué falló. Se renueva por
tamaño (guarda los últimos 5 MB) y nunca contiene contraseñas.
