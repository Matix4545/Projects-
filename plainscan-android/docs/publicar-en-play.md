# Cómo publicar EscaneaYA en Google Play

Guía paso a paso para la primera publicación. Los textos de la ficha están en
[`play-store-es.md`](play-store-es.md) (México y Latinoamérica),
[`play-store-pt-BR.md`](play-store-pt-BR.md) (Brasil) y [`play-store-en-US.md`](play-store-en-US.md)
(Estados Unidos), y las imágenes en [`play/`](play/), en una carpeta por ficha.

## Lo que ya está listo

| Archivo | Para qué |
| --- | --- |
| `EscaneaYA-1.4.8.aab` | El paquete que se sube a Play (ID `com.escaneaya.app`, versión 1.4.8, código 16). Sin anuncios. |
| `escaneaya-upload.jks` + `LEEME-llave.txt` | Tu **llave de subida** y su contraseña. Guárdalas; no las subas a GitHub ni las compartas. |
| `docs/play-store-icon-512.png` | Ícono de alta resolución (512 × 512). |
| `docs/play/es-419/`, `latam/`, `pt-BR/`, `en-US/` | Imágenes de cada ficha: `captura-1.png` … `captura-8.png` (1080 × 1920) y `grafico-destacado-1024x500.png`. |
| `docs/privacidad.html` | Aviso de privacidad en español, inglés y portugués, en una sola página (Play exige un enlace público). |

> El `.apk` con la misma firma sirve para instalarlo a mano en tu celular y probarlo. A Play se
> sube el `.aab`.
>
> `EscaneaYA-1.4.8-PRUEBA-Pro-abierto.apk` tiene todo Pro abierto sin pagar, para que pruebes las
> funciones antes de que exista la suscripción. **Es solo para ti: no la subas a Play ni la
> compartas.**

---

## 1. Crea tu cuenta de desarrollador (una sola vez)

1. Entra a **play.google.com/console/signup** con la cuenta de Google que quieras usar para tus apps.
2. Elige **«Para ti» (cuenta personal)**. La cuenta de organización pide número D-U-N-S.
3. Paga la cuota única de **25 USD** con tarjeta.
4. Verifica tu identidad (INE o pasaporte), tu correo y tu teléfono. Los datos que escribas deben ser
   iguales a los del documento. Google da pocos intentos: foto completa, con las cuatro esquinas,
   nítida y sin reflejos.
5. Confirma que tienes un celular Android: en el inicio de Play Console sale un código QR para
   instalar la app **Google Play Console**. Sirve un celular con Android 10 o más, sin root, y se
   entra con la misma cuenta de Google.
6. El **correo de contacto del desarrollador** que pongas será público en la ficha. Usa uno que no
   te importe mostrar (puedes crear un Gmail solo para la app).
7. **Tu nombre legal y tu país** también pueden salir, y **tu dirección completa si cobras** (y Pro es
   un cobro). Antes de lanzar, revisa lo que verá la gente en **Cuenta de desarrollador → Detalles de
   la cuenta → Perfil de desarrollador**.

La verificación de identidad tarda de unas horas a unos días.

## 2. Crea la app

**Inicio → Crear app**:

- Nombre: `EscaneaYA: Trámites, INE y PDF`
- Idioma predeterminado: **Español (Latinoamérica) – es-419**
- App o juego: **App** · Gratis o de pago: **Gratis**
- Acepta las dos declaraciones (políticas del programa y leyes de exportación de EE. UU.).

> Elige «Gratis» aunque vendas Pro: descargar la app es gratis y Pro es una suscripción dentro de
> ella. «Gratis» ya no se puede cambiar a «De pago» después.

## 3. Publica el aviso de privacidad

Play pide un enlace público que no se pueda editar por cualquiera. Opciones, de la más rápida a la
más formal:

1. **La página que ya está hecha en claude.ai** (enlace en el mensaje del chat). Ábrela, toca
   **Compartir** y publícala con enlace público; copia ese enlace. Trae los tres idiomas, así que
   sirve para todas las fichas.
2. **GitHub:** el archivo `docs/privacidad.md` de este repositorio, que es público:
   `https://github.com/matix4545/projects-/blob/claude/adoring-ride-3ek3zj/plainscan-android/docs/privacidad.md`
   (sirve mientras exista esa rama; si la unes a `main`, cambia el enlace a la versión de `main`).
3. **Google Sites** (sites.google.com): crea un sitio, pega el texto de `privacidad.md` y toca
   **Publicar**.

En la sección «Contacto» el aviso remite al correo de la ficha de Play. Si quieres, escribe ahí tu
correo directamente.

## 4. Contenido de la app

**Política → Contenido de la app**. Responde así:

| Sección | Respuesta |
| --- | --- |
| Política de privacidad | El enlace del paso 3. |
| Acceso a la app | **Toda o parte de la funcionalidad está restringida** → agrega instrucciones: «No hay usuario ni contraseña. Escanear es gratis; las demás funciones se abren con la suscripción de Google Play “EscaneaYA Pro” (producto escaneaya_pro).» |
| Anuncios | **No, mi app no contiene anuncios.** |
| Clasificación del contenido | Correo de contacto → categoría **«Todas las demás apps» (utilidad/productividad)** → responde **No** a violencia, sexo, lenguaje, drogas, apuestas, interacción entre usuarios y compartir ubicación, y **Sí** a compras digitales (la suscripción). Resultado esperado: **para todo público (3+)**. |
| Público objetivo | **18 años o más** (así no aplica la política de Familias). |
| Seguridad de los datos | Ver la tabla de abajo. |
| ID de publicidad | **No** (la app no lo usa; no tiene el permiso `AD_ID`). |
| Apps gubernamentales | **No** (no la desarrolla ni la encarga una dependencia de gobierno). |
| Funciones financieras | **Mi app no ofrece ninguna de estas funciones.** |
| Salud | **Mi app no tiene funciones de salud.** |
| Noticias | **No.** |

### Seguridad de los datos

La app no recopila nada por sí misma, pero el escáner y el lector de texto de Google Play Services
(ML Kit) envían a Google datos técnicos de diagnóstico, y Google pide declararlos.

1. ¿Tu app recopila o comparte alguno de los tipos de datos obligatorios? **Sí.**
2. ¿Todos los datos recopilados se encriptan en tránsito? **Sí.**
3. ¿Ofreces una forma de solicitar que se borren los datos? **No** (no hay cuentas ni servidores).
4. Tipos de datos: marca solo estos dos.

| Tipo de dato | Recopilado | Compartido | Efímero | Obligatorio | Propósito |
| --- | --- | --- | --- | --- | --- |
| Información y rendimiento de la app → **Diagnóstico** | Sí | No | No | Obligatorio | **Estadísticas** |
| **ID del dispositivo u otros ID** | Sí | No | No | Obligatorio | **Estadísticas** |

No marques fotos, archivos ni documentos: las imágenes se procesan dentro del celular y nunca se
envían. Tampoco marques datos de pago ni historial de compras: el cobro lo hace Google Play, y la
app solo consulta en el celular si la suscripción está activa, sin mandarlo a ningún lado.

## 5. Ficha de Play Store

**Crecimiento → Presencia en la tienda → Ficha principal de Play Store**:

- **Nombre, descripción breve y descripción completa:** cópialos de `play-store-es.md`.
- **Ícono:** `docs/play-store-icon-512.png`.
- **Gráfico destacado:** `docs/play/es-419/grafico-destacado-1024x500.png`.
- **Capturas de teléfono:** `docs/play/es-419/captura-1.png` a `captura-8.png`, en ese orden.
- Tablets y Chromebook: no son obligatorias; déjalas vacías.

Después, las de los otros mercados. La app ya se adapta sola a cada país; esto es para que la tienda
también:

1. **Brasil y Estados Unidos:** en la ficha principal, **Administrar traducciones → Agregar tus
   propios textos**, elige **Portugués (Brasil)** e **Inglés (Estados Unidos)**, y copia el texto y
   las imágenes de cada uno (`docs/play/pt-BR/` y `docs/play/en-US/`). Si no subes imágenes propias,
   Play muestra las mexicanas.
2. **Resto de Latinoamérica:** una **ficha personalizada** por país con «cédula o DNI» en lugar de
   INE. El texto está al final de `play-store-es.md` y las imágenes en `docs/play/latam/`.

**Configuración de la tienda**: categoría **Productividad**, etiquetas «Escáner de documentos» y
«PDF», y el correo de contacto.

## 6. Crea la suscripción EscaneaYA Pro

Sin este paso la app funciona, pero la pantalla de Pro dirá que los planes no están disponibles.
**La app toma los precios de Google Play**, así que puedes cambiarlos aquí cuando quieras, sin una
versión nueva.

1. **Perfil de pagos:** Play Console te lo pide en **Configuración → Perfil de pagos**. Necesitas
   tu nombre legal, dirección, RFC y una cuenta de banco a tu nombre. Ahí te deposita Google cada mes.
2. **Sube primero el `.aab`** a una pista de prueba (paso 7): Play solo deja crear productos cuando
   ya recibió un paquete que usa cobros.
3. **Monetizar con Play → Productos → Suscripciones → Crear suscripción:**
   - ID del producto: `escaneaya_pro` (exactamente así; no se puede cambiar después)
   - Nombre: `EscaneaYA Pro`
4. Dentro de la suscripción, **Agregar plan básico** tres veces, los tres de **renovación automática**:

   | ID del plan básico | Periodo | Precio en México |
   | --- | --- | --- |
   | `semanal` | Semanal | $5.00 MXN (ver la nota) |
   | `mensual` | Mensual | $9.99 MXN |
   | `anual` | Anual | $99.99 MXN |

   **Nota sobre el semanal:** con el mes a $9.99, la semana tiene que costar menos que eso para tener
   sentido. $5 es una sugerencia; si Play no te deja ponerlo por ser menor que su mínimo, usa el
   mínimo que te muestre. Si más adelante subes el mes, sube también la semana.

   Para los demás países, Play convierte el precio solo. Revisa sobre todo **Brasil** y **Estados
   Unidos** y pon ahí el que quieras: el precio mexicano convertido puede quedar muy bajo para EE. UU.
   Toca **Activar** en cada plan.
5. **Los 7 días gratis.** En **cada uno** de los tres planes: **Agregar oferta** → ID `prueba-7-dias` →
   elegibilidad **Adquisición de clientes nuevos, nunca tuvo esta suscripción** → fase **Prueba
   gratuita de 7 días** → **Activar**.
   - Con esa elegibilidad cada persona tiene **una sola prueba**, aunque cambie de plan.
   - La app la muestra sola: el botón dice «Probar 7 días gratis» y abajo sale la fecha del primer
     cobro, cuánto es y cómo cancelar, como lo exige Google. A quien ya la usó le dice «Suscribirme».
   - Si solo la activas en un plan, la app la ofrece solo en ese.
   - La pantalla de Pro enseña la prueba día por día (hoy, el aviso y el cobro). Dos días antes del cobro el
     celular avisa, si la persona dio permiso de notificaciones; si ya canceló, no avisa.
6. **Probar sin que te cobren:** busca **Pruebas de licencias** en la configuración de Play Console
   y agrega tu Gmail y los de tus testers. Con esas cuentas la compra usa una «tarjeta de prueba» y
   se renueva en minutos en lugar de meses. Instala la app desde el enlace de la prueba, compra Pro
   y revisa que se abran las funciones. **Haz esta prueba antes de lanzar:** el cobro real solo se
   puede comprobar dentro de Play.

**Elige bien el primer precio:** subirlo después es más difícil que bajarlo, porque a quien ya paga
hay que avisarle o pedirle que acepte. Para atraer gente es mejor una oferta que un precio base bajo.

## 7. Prueba cerrada: 12 personas durante 14 días (obligatoria)

Las cuentas personales nuevas no pueden publicar en producción hasta hacer una prueba cerrada con
**al menos 12 testers que la tengan aceptada 14 días seguidos**.

1. **Pruebas → Prueba cerrada → Alpha → Administrar pista**.
2. **Testers → Crear lista de correos**: agrega los Gmail de tus testers. Junta **15 a 20** para
   tener margen; si alguien se sale, el conteo de 14 días se cae por debajo de 12.
3. **Crear versión**:
   - Cuando lo pida, acepta **Firma de apps de Google Play** (opción recomendada). Google guarda la
     llave final de la app; tú solo usas la de subida.
   - Sube `EscaneaYA-1.4.8.aab`.
   - Nombre de la versión: `1.4.8`.
   - Notas de la versión, con las etiquetas de idioma como las pide Play:
     ```
     <es-419>
     Toca Escanear y la app reconoce qué es: un recibo abre el gasto, una tarjeta abre el contacto y tu INE queda a tamaño real. Nuevo: ves cómo lee tu hoja, un widget para escanear desde tu pantalla de inicio y, en tus gastos, si llevas más o menos que el mes pasado. Protege tus documentos, encriptados en tu celular, y saca una copia de todo a tu Drive. En español, inglés y portugués.
     </es-419>
     <pt-BR>
     Toque em Escanear e o app reconhece o que é: um recibo abre o gasto, um cartão abre o contato e o RG fica em tamanho real. Novo: veja o app ler sua folha, um widget para escanear na tela inicial e, nos gastos, se você gasta mais ou menos que no mês passado. Proteja seus documentos, criptografados no celular, e guarde uma cópia de tudo no Drive. Em português, com CPF, CNPJ e boleto.
     </pt-BR>
     <en-US>
     Tap Scan and the app knows what it is: a receipt opens the expense, a business card opens the contact and an ID goes to real size. New: watch it read your page, a widget to scan from your home screen and, in expenses, whether you’re spending more or less than last month. Protect your documents, encrypted on your phone, and keep a copy of everything in your Drive. In English, for US paperwork.
     </en-US>
     ```
4. **Países**: México, los de Latinoamérica que quieras, Brasil y Estados Unidos.
5. **Revisar versión → Iniciar lanzamiento en Alpha**. Google la revisa (de horas a unos días).
6. Cuando esté aprobada, copia el **enlace para unirse** («Unirse en la Web») y mándalo a tus
   testers. Cada uno debe abrirlo con su Gmail, tocar **«Convertirse en verificador»** e instalar
   la app desde Play.

**Mensaje para tus testers (WhatsApp):**

```
¡Hola! Estoy por publicar mi app EscaneaYA (deja listos los papeles de tus trámites, sin anuncios) y Google me pide 12 personas que la prueben 14 días. ¿Me ayudas? 🙏

1. Pásame el correo de Gmail que usas en tu celular.
2. Cuando te avise, abre este enlace y toca «Convertirse en verificador»: [ENLACE]
3. Instálala desde Play Store, úsala un par de veces y no la desinstales en 14 días.

Si algo no te gusta o falla, dímelo. ¡Gracias!
```

Durante los 14 días puedes subir versiones nuevas: los testers las reciben como actualización y el conteo no se reinicia.

## 8. Solicita acceso a producción

Al cumplir los 14 días aparece **Panel → Solicitar acceso a producción**. Google pregunta:

- cómo reclutaste a los testers y qué tan fácil fue;
- qué comentarios te dieron y qué cambiaste por ellos;
- para quién es la app y qué valor ofrece (por ejemplo: «Dejar listos los papeles de un
  trámite en México: copia de la INE, PDF del tamaño que pide el portal y estado de cuenta en
  Excel, sin anuncios y todo en el celular»);
- cómo sabes que está lista para publicarse.

Responde con detalle y honestidad; respuestas de una línea son la causa más común de rechazo. La
respuesta llega en unos 7 días o menos.

Con el acceso aprobado: **Producción → Crear versión → Agregar de la biblioteca** (el mismo `.aab`)
o sube uno más nuevo, elige países y lanza. La revisión tarda de horas a unos días.

## 9. Actualizaciones

- Cada `.aab` nuevo debe tener un **código de versión mayor** (17, 18, …; el 20 está apartado para la versión con anuncios) y firmarse con la **misma
  llave de subida**. Pídeme la versión y la armo.
- Lo que digan las notas de la versión es lo que los usuarios ven en «Novedades».
- La versión **con anuncios** (1.5.0, código 20) lleva otros textos y otras respuestas en Play Console:
  sigue [`con-anuncios/README.md`](con-anuncios/README.md) antes de subirla.

## 10. Cuida la llave de subida

- Guarda `escaneaya-upload.jks` y `LEEME-llave.txt` en **dos lugares** (por ejemplo, Google Drive y
  una memoria USB).
- Si la pierdes, no se pierde la app: en **Configuración → Integridad de la app → Firma de apps**
  puedes pedir a Google que **restablezca la llave de subida** con una nueva.
- Nunca la subas al repositorio (es público) ni la mandes por chat.

## 11. La versión que tienes instalada a mano

Las versiones 1.0 a 1.2.0 que instalaste con el APK usan otro ID (`app.plainscan`), así que la de
Play se instala aparte y verás dos íconos. Antes de borrar la vieja, comparte o guarda los
documentos que quieras conservar; después desinstálala.

## Por qué Play podría rechazarla, y cómo ya se cuidó

| Riesgo | Qué se hizo |
| --- | --- |
| Mencionar INE, SAT o IMSS sin aclarar que no eres gobierno | La descripción completa dice que la app no está afiliada a ninguna dependencia. |
| Aviso de privacidad que no coincide con «Seguridad de los datos» | Ambos declaran lo mismo: diagnóstico de Google Play Services, nada más. |
| Pedir permisos sensibles | Solo pide el de cobros de Google Play (`BILLING`), el de notificaciones (al empezar una prueba gratis, para avisar antes del cobro), saber cuándo se reinicia el celular y uno interno de Android; ni cámara, ni internet, ni contactos, ni archivos. |
| Capturas que no muestran la app real | Son pantallas reales de la app con documentos de ejemplo. |
| Suscripción poco clara | La pantalla de Pro muestra precio, periodo, días gratis, que se renueva sola y cómo cancelarla antes de cobrar, y tiene «Ya soy Pro» para recuperar la compra. |
| Anunciar como gratis algo que se paga | La descripción separa lo gratis de lo que es Pro, y las capturas de funciones de pago dicen «Con EscaneaYA Pro». |
| targetSdk viejo | targetSdk 37, el más reciente. |
