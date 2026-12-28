# Guía de usuario

Esta guía es para el dueño o el encargado del negocio que administra el Gestor de inventario.
Explica qué hace cada opción y por qué. Por ahora cubre el **doble factor** y las pestañas
**Usuarios**, **Parámetros** y **Auditoría**; se irá completando con el resto de la aplicación.

## Quién puede hacer qué

La aplicación tiene dos tipos de cuenta (roles):

- **Administrador:** puede hacer todo. Maneja el catálogo (productos, categorías y
  proveedores), registra ajustes de stock, crea y administra las cuentas, cambia los
  parámetros de seguridad, consulta la auditoría, exporta a CSV, genera reportes PDF y guarda
  copias de seguridad.
- **Vendedor:** consulta los productos y registra entradas y salidas de mercadería. No ve
  las pestañas de administración ni los botones de exportar, de reportes PDF y de copia de
  seguridad.

Conviene que cada persona tenga su propia cuenta: así cada movimiento queda registrado con
el nombre de quien lo hizo.

## Iniciar y cerrar sesión

- Escribe tu usuario y tu contraseña y pulsa **Entrar**.
- Si te equivocas, la aplicación siempre dice "Usuario o contraseña incorrectos", sin aclarar
  cuál de los dos falló. Así nadie puede averiguar qué usuarios existen.
- Después de **5 intentos fallidos seguidos**, la cuenta queda bloqueada **5 minutos**. Si
  siguen los errores, cada nuevo bloqueo es más largo: **15 minutos** y después **1 hora**.
  Entrar bien vuelve todo a cero. Ten en cuenta que cualquiera frente a la PC podría bloquear
  una cuenta a propósito equivocándose varias veces; otro administrador puede quitar ese
  bloqueo enseguida con **Desbloquear** (pestaña Usuarios).
- Si la aplicación dice que la cuenta puede estar bloqueada y no sabes por qué, consulta a otro
  administrador: en la pestaña Usuarios ve si dice "Bloqueada".
- Si se llega a **100 intentos fallidos seguidos**, la cuenta queda **bloqueada hasta que otro
  administrador la desbloquee** (pestaña Usuarios, botón **Desbloquear**). Tantos errores
  seguidos indican que alguien está probando contraseñas o códigos.
- Cuentan como intentos fallidos las contraseñas y los códigos equivocados, también la
  contraseña que se pide con la sesión abierta (en **Cambiar mi contraseña** y **Doble
  factor**). Si con eso se bloquea la cuenta, la sesión se cierra.

### Tener dos administradores

Conviene que haya **dos cuentas de administrador** (por ejemplo, el dueño y una persona de
confianza). Si una queda bloqueada, pierde el teléfono del doble factor o vence, la otra puede
arreglarlo desde la pestaña Usuarios.

**Si eres el único administrador y tu cuenta quedó bloqueada por los 100 intentos:** desde la
aplicación no se puede desbloquear (y restaurar una copia de seguridad no conviene: perderías
lo cargado después). Hace falta ayuda técnica: con la aplicación cerrada, abrir
`inventario.db` con un programa como DB Browser for SQLite y poner en `0` el campo
`fallos_seguidos` de tu cuenta en la tabla `usuarios`. Ese cambio no queda en la auditoría.
Después, crea un segundo administrador.
- Al terminar de trabajar, pulsa **Cerrar sesión**, sobre todo si otra persona va a usar la PC.

## Doble factor (administradores)

Las cuentas de administrador necesitan, además de la contraseña, un **código de 6 dígitos**
que muestra una app en tu teléfono y que cambia cada 30 segundos. Así, aunque alguien vea o
adivine tu contraseña, no puede entrar sin tu teléfono. Los vendedores no lo usan.

### Qué app instalar

Cualquier app de autenticación gratuita sirve, por ejemplo **Google Authenticator**,
**Microsoft Authenticator** o **Aegis** (Android). No hace falta internet para usarla.

### Activarlo

La primera vez que un administrador entra sin doble factor, la aplicación pide activarlo y no
deja seguir hasta hacerlo (también puedes cerrar sesión y hacerlo más tarde).

1. En la app del teléfono, toca **+** y elige **Escanear un código QR**. Apunta la cámara al
   código QR de la pantalla. La app agrega la cuenta sola, con el nombre "Gestor de
   inventario" y tu usuario.
2. **Si no puedes escanearlo** (por ejemplo, la cámara no enfoca): en la app elige
   **Introducir una clave de configuración** y escribe la clave que aparece debajo del QR (los
   espacios no importan). La clave tiene **solo letras de la A a la Z y números del 2 al 7**:
   no hay 0 ni 1, así que lo que parece un 0 es la letra O y lo que parece un 1 es la letra I.
   El tipo es **basada en el tiempo**.
3. La app empieza a mostrar un código de 6 dígitos. Escríbelo en la pantalla de la
   aplicación y pulsa **Activar**.
4. Aparecen tus **10 códigos de recuperación** (más abajo se explica para qué son). Anótalos
   en papel, marca "Ya los anoté en un lugar seguro" y pulsa **Continuar**.

**El código QR, la clave y los códigos de recuperación se muestran una sola vez.** No los
guardes en la PC ni les saques una foto: quien los tenga podría usarlos.

Si la aplicación dice que el código no coincide, revisa (si la escribiste a mano) que la clave
esté bien y que la
**hora del teléfono y la de la PC sean correctas** (con la hora automática activada en los
dos). Una diferencia de más de un minuto hace que los códigos no coincidan.

### Entrar con el doble factor

1. Escribe tu usuario y tu contraseña, como siempre.
2. Escribe el código de 6 dígitos que muestra la app en ese momento y pulsa **Entrar**.

- Cada código sirve **una sola vez**. Si acabas de usar uno (por ejemplo, al activarlo), la
  aplicación dice "Ese código ya se usó. Espera el siguiente en tu teléfono": espera a que la
  app muestre otro (cambia cada 30 segundos). Ese intento también cuenta para el bloqueo.
- Si pasan **2 minutos** sin escribir el código, la aplicación vuelve al inicio de sesión.
- Los códigos equivocados cuentan para el mismo bloqueo de **5 intentos** que la contraseña.

### Códigos de recuperación

Son 10 códigos como `K7P2-9XQM-4TRW-HC3D-8VNB`. Sirven para entrar **si no tienes el
teléfono**: en lugar del código de 6 dígitos, escribe uno de ellos (con o sin guiones, en
mayúsculas o minúsculas).

- Cada uno sirve **una sola vez**. La aplicación te dice cuántos te quedan.
- Cuando te queden 2 o menos, la aplicación te avisa al entrar: configura de nuevo el doble
  factor para obtener 10 nuevos.
- Guárdalos en papel, bajo llave, en un lugar distinto de la PC y del teléfono.

### Si pierdes o cambias el teléfono

- **Si hay otro administrador:** pídele que use **Reiniciar doble factor** en la pestaña
  Usuarios. Te dará también una contraseña temporal: la próxima vez que entres, la aplicación
  te pedirá cambiarla y después activar el doble factor con el teléfono nuevo. Quien lo
  reinicia debe comprobar **en persona** que eres tú quien lo pide.
- **Si eres el único administrador:** entra con uno de tus **códigos de recuperación** y
  pulsa **Doble factor** en la barra superior. Escribe tu contraseña y activa el teléfono
  nuevo. Los códigos de recuperación anteriores dejan de servir y recibes 10 nuevos.
- **Si eres el único administrador y además perdiste los códigos de recuperación:** desde la
  aplicación no se puede recuperar el acceso (restaurar una copia de seguridad no sirve: la
  copia también tiene el doble factor activado). Hace falta ayuda técnica para borrar la clave
  de tu cuenta directamente en la base de datos. Por eso conviene tener **dos
  administradores**, o guardar muy bien los códigos.

También usa **Doble factor** en la barra para pasar el doble factor a un teléfono nuevo
mientras todavía tienes el viejo.

### Si la hora de la PC estaba adelantada

Si alguien entra mientras la PC tiene la hora adelantada y después se corrige, la aplicación
puede rechazar los códigos del teléfono, aunque estén bien. Pasa porque no acepta códigos de una
hora anterior a la del último que usaste.

1. Comprueba que la hora de la PC y la del teléfono estén bien (con la hora automática activada).
2. Entra con uno de tus **códigos de recuperación**.
3. Pulsa **Doble factor** en la barra y configúralo de nuevo. Así los códigos vuelven a servir
   enseguida.

Si no lo configuras de nuevo, los códigos vuelven a servir cuando el reloj llegue a la hora
adelantada: si era un día, al día siguiente. No insistas con los códigos rechazados: cada uno cuenta
como intento fallido. Si no tienes códigos de recuperación, otro administrador puede usar
**Reiniciar doble factor**.

### Las copias de seguridad contienen las claves

La **copia de seguridad** que guardas con el botón de la barra contiene, entre otras cosas, las
claves del doble factor de los administradores. Quien tenga esa copia y sepa usarla podría
generar sus códigos. **Guarda las copias en un lugar seguro** (un pendrive bajo llave o un
disco cifrado), igual que los códigos de recuperación.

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
- **Restablecer contraseña:** para quien olvidó la suya. También quita el bloqueo de unos
  minutos (no el de los 100 intentos: para eso está **Desbloquear**). La persona tendrá que
  cambiarla al entrar.
- **Desactivar:** la persona ya no puede entrar, pero sus movimientos se conservan. Úsalo
  cuando alguien deja de trabajar en el negocio, en lugar de borrar la cuenta.
- **Reactivar:** vuelve a habilitar una cuenta desactivada.
- **Reiniciar doble factor:** para un administrador que perdió o cambió el teléfono (ver
  "Si pierdes o cambias el teléfono"). Escribe antes una contraseña temporal en los campos de
  contraseña, como al restablecer: la persona deberá cambiarla al entrar y recién después
  activará el doble factor. Así, si alguien le había robado la contraseña, no puede inscribir
  su propio teléfono. Queda registrado en la auditoría.
- **Desbloquear:** para una cuenta bloqueada por intentos fallidos (en la columna **Estado**
  dice "Bloqueada"): la de los 100 intentos seguidos, que solo se quita así, o una bloqueada
  por unos minutos, para no esperar. Antes de desbloquearla, averigua qué pasó: si no fue esa
  persona, restablece también su contraseña. Queda registrado en la auditoría. Tu propia cuenta
  no la puedes desbloquear.

**Contraseñas temporales (al restablecer o al reiniciar el doble factor):** quien la escribe la
conoce, así que podría entrar antes que la otra persona. Por eso: comunícala en persona, y que
la persona entre y la cambie cuanto antes. **Si tu contraseña temporal no funciona, avísale
enseguida a otro administrador:** alguien pudo haberla usado y cambiado antes que tú. En la
pestaña Auditoría se ve quién la restableció.

La columna **Doble factor** muestra "Activado", "Pendiente" (un administrador que todavía no
lo activó) o "No aplica" (vendedores). Si pasas a un administrador a vendedor, su doble
factor se borra; si vuelve a ser administrador, lo activa de nuevo al entrar.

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
  `contraseña123` o `qwerty`), las que contienen el nombre de usuario o la palabra
  "inventario", y las que repiten un solo carácter (`zzzzzzzzzzzzzzz`). La aplicación
  explica el motivo del rechazo.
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
  de seguridad, CSV o reporte PDF), el archivo no se guarda.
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

## Reportes PDF (solo administrador)

Los reportes sirven para imprimir o enviar el estado del inventario. Usan siempre los datos
guardados en ese momento, no lo que muestra la tabla con sus filtros.

- **Stock actual** (pestaña Productos, botón **Reporte PDF**): todos los productos con su
  stock, mínimo, precio y valor (precio × stock), y el valor total del inventario.
- **Stock bajo** (mismo botón): los productos con stock igual o menor que su mínimo y
  cuántas unidades faltan para llegar al mínimo.
- **Movimientos** (pestaña Movimientos, botón **Reporte PDF**): pide las fechas **desde** y
  **hasta** (las dos incluidas, en formato dd/mm/aaaa) y lista las entradas, salidas y
  ajustes de ese periodo, con quién los registró y los totales. Propone las fechas del
  filtro de la tabla o, si no hay filtro, del primer día del mes hasta hoy. Si una fecha
  está mal escrita, avisa y puedes corregirla ahí mismo.

Cada reporte lleva el título, la fecha y hora en que se generó, quién lo generó, los filtros
usados y, al pie de cada hoja, "Página X de Y". Los montos van en guaraníes, sin decimales.

- Si no hay datos, el reporte se genera igual y lo dice: sirve como constancia.
- Si eliges un archivo que ya existe, se reemplaza solo cuando el nuevo reporte quedó
  completo. Si algo falla al guardar, el archivo anterior queda como estaba.
- La fuente del PDF tiene las letras del castellano y del guaraní (ẽ, ĩ, ũ, ỹ, g̃) y el
  símbolo ₲. Si un nombre tiene un carácter que la fuente no tiene (por ejemplo, un emoji),
  en el PDF aparece **?** y la aplicación avisa cuántos fueron.
- Cada reporte generado queda en la auditoría (qué reporte, filtros, cantidad de filas y dónde
  se guardó).
- **En Linux**, los PDF y los CSV que guarda la aplicación solo los puede abrir el usuario de
  la PC que los creó (permisos `600`), aunque reemplacen un archivo que antes era visible
  para otros. Si necesitas que otra cuenta de la PC los vea, cópialos o cambia sus permisos.

## Abrir los CSV en Excel

Los CSV (los de **Exportar CSV** y los del archivado de registros) están protegidos para que
Excel no ejecute como fórmula un texto que alguien haya escrito en la aplicación. Por eso un
texto que empieza con `=`, `+`, `-` o `@` aparece con un apóstrofo (`'`) delante. También lo
lleva un signo de esos que venga justo después de una coma, un punto y coma o un salto de línea.

**Al abrir el CSV, elige el punto y coma (`;`) como único separador.** Si eliges además el
espacio o los dos puntos, un texto escrito a propósito todavía podría tomarse como fórmula.

**Atención:** si guardas el CSV desde Excel y lo vuelves a abrir, Excel puede quitar esa
protección. Si necesitas trabajar sobre los datos, guárdalos como libro de Excel (`.xlsx`) y
deja el CSV original como está. Si Excel muestra una advertencia de seguridad al abrir un
CSV, no la aceptes sin saber de dónde viene.

## Auditoría (solo administrador)

Muestra quién hizo cada cambio importante, cuándo, y cómo estaba antes y cómo quedó. Sirve
para aclarar dudas ("¿quién cambió este precio?") y para detectar usos indebidos.

Arriba se elige qué ver:

- **Auditoría:** cambios en cuentas (altas, roles, vencimientos, desactivaciones,
  contraseñas restablecidas o cambiadas, doble factor activado o reiniciado, códigos de
  recuperación usados), en los parámetros, en categorías, proveedores y
  productos (incluido cada cambio de precio, que aparece aparte), las copias de seguridad
  manuales, las exportaciones a CSV, los reportes PDF y los cierres de sesión (a mano o por
  inactividad).
  Cuando lo hace la propia aplicación (por ejemplo, desactivar una cuenta vencida o archivar
  registros) aparece como **Sistema**.
- **Accesos:** los inicios de sesión completos y los intentos rechazados, con su resultado
  (correcto, contraseña incorrecta, código incorrecto, bloqueo activado, cuenta bloqueada,
  cuenta inactiva, usuario inexistente). Si un administrador pone bien la contraseña pero no
  llega a escribir el código, eso no aparece. Varios intentos fallidos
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
