# Ficha de Google Play (español, México y Latinoamérica)

Texto listo para copiar en Play Console → Presencia en la tienda → Ficha principal.
Idioma de la ficha: **Español (Latinoamérica) – es-419**. Puedes añadir también **es-MX** con el mismo texto.

## Nombre de la app (máx. 30 caracteres)

```
EscaneaYA: Escáner INE y PDF
```

(28 caracteres. Debajo del ícono del celular aparece solo «EscaneaYA».)

## Descripción breve (máx. 80 caracteres)

```
Escanea y manda PDF por WhatsApp. Sin anuncios ni marca de agua. INE y banco.
```

## Descripción completa (máx. 4000 caracteres)

```
Escanea tus documentos y mándalos por WhatsApp en segundos. Sin anuncios, sin marca de agua y sin crear cuenta.

EscaneaYA es el escáner hecho para el papeleo de México y Latinoamérica. Todo se procesa en tu celular: tus documentos no se suben a ninguna nube.

GRATIS, SIN LÍMITE DE PÁGINAS
★ Escanea con detección automática de bordes, una hoja o veinte seguidas en un solo PDF.
★ Cada escaneo sale limpio: fondo blanco parejo, sin sombras ni papel amarillento, texto nítido, la hoja derecha y sin orillas de la mesa.
★ Nombres claros: Recibo_Luz_Dic2026.pdf en lugar de Scan_20261215_001. Reconoce recibos, constancias, actas, estados de cuenta y más.
★ Manda el PDF directo por WhatsApp, compártelo, guárdalo o imprímelo.
★ Ordena, gira y borra páginas. Busca por nombre y filtra por identidad, recibos, banco, fiscal o trabajo.

CON ESCANEAYA PRO (SUSCRIPCIÓN)
★ ESTADOS DE CUENTA A EXCEL: escanea el estado de cuenta o importa el PDF del banco. Los movimientos salen en columnas: fecha, descripción, referencia, cargo, abono y saldo, con totales. La app comprueba que saldo inicial, cargos y abonos cuadren con el saldo final y te marca los renglones que conviene revisar. Pensado para contadores y negocios.
★ INE Y PASAPORTE: frente y vuelta en una sola hoja, al tamaño real de la credencial, como la copia de una papelería.
★ MARCA «SOLO PARA TRÁMITE»: cruza tu identificación con una marca y la fecha para que la copia no sirva para otra cosa.
★ RESCATA RECIBOS VIEJOS: oscurece la tinta desteñida de tickets y copias borrosas. Solo aclara y oscurece lo que ya está en la foto; nunca inventa letras ni números.
★ EDITA PÁGINAS: marcador, pluma, texto, tapa datos privados para siempre y limpia manchas.
★ FIRMA con el dedo y ponla donde haga falta.
★ COPIA TU CURP, RFC Y CLABE con un toque. Solo muestra datos que pasan la validación del dígito verificador.
★ PDF LIGERO: menos de 2 MB para portales o menos de 1 MB para correo, sin que el texto deje de leerse.
★ IMPORTA PDF Y FOTOS, une documentos y sepáralos por página.
★ CONVIERTE a Word o a imágenes JPG, y busca dentro del texto de tus documentos.
★ CANDADO: abre la app con tu huella, tu rostro o el PIN del celular.

PRIVACIDAD DE VERDAD
EscaneaYA ni siquiera tiene permiso para usar internet. Sin cuenta, sin anuncios y sin rastreadores de publicidad. Tus documentos solo salen de tu celular cuando tú los compartes.

SOBRE LA SUSCRIPCIÓN
EscaneaYA Pro es opcional, mensual o anual. El precio de tu país aparece en la app antes de pagar. Google Play hace el cobro y la suscripción se renueva sola hasta que la canceles en Google Play → Pagos y suscripciones. Si la cancelas, tus documentos se quedan en tu celular.

EscaneaYA es una app independiente: no está afiliada al INE, al SAT, al IMSS, a ningún banco ni a ninguna dependencia de gobierno. Los trámites se hacen en el portal oficial de cada dependencia.

Requiere Android 7.0 o superior con Google Play Services.
```

## Categoría y etiquetas

- Categoría: **Productividad**
- Etiquetas: Escáner de documentos, PDF, Productividad, Herramientas

## Palabras clave cubiertas en el texto

escáner sin marca de agua · escanear INE dos lados · INE frente y vuelta · comprimir PDF para trámite ·
PDF menos de 2 MB · portal SAT · IMSS · Infonavit · constancia de situación fiscal · CURP · RFC · CLABE ·
comprobante de domicilio · recibo de luz · firma · escáner PDF · enviar por WhatsApp ·
estado de cuenta a Excel · PDF a Excel · escáner para contadores

Google Play no tiene un campo de palabras clave: las toma del nombre, la descripción breve y la completa.
Por eso las más importantes («escáner», «INE», «PDF», «sin marca de agua», «WhatsApp») están en
las dos primeras.

## Capturas de pantalla (teléfono, 1080 × 1920)

Listas en `docs/play/`, en este orden. Se generan con documentos inventados:
`./gradlew :app:testDebugUnitTest --tests '*StoreScreenshots*' -PscreenshotsDir=<carpeta>` y luego
`python3 tools/frame_listing.py <carpeta> docs/play-store-icon-512.png docs/play`.

1. `captura-1.png`: «Escanea tu papeleo y mándalo ya» (inicio)
2. `captura-2.png`: «Fotos chuecas, copias limpias» (antes y después de un recibo con sombra)
3. `captura-3.png`: «Tu estado de cuenta en Excel» (movimientos y «Cuadra al centavo»)
4. `captura-4.png`: «Tu INE completa en una sola hoja» (con la marca «Solo para trámite»)
5. `captura-5.png`: «Recibos viejos, otra vez legibles» (Mejorar página en B/N Fuerte)
6. `captura-6.png`: «Tapa tus datos antes de mandar» (editor de páginas)
7. `captura-7.png`: «Copia tu CURP, RFC y CLABE» (datos encontrados)

Las que muestran funciones de pago llevan la etiqueta «Con EscaneaYA Pro», como pide Google.

## Gráfico destacado

`docs/play/grafico-destacado-1024x500.png` (1024 × 500): ícono, nombre, «Tu papeleo, limpio y
enviado por WhatsApp en segundos» y el antes y después.

## Ícono de alta resolución

`docs/play-store-icon-512.png` (512 × 512, cuadrado; Play redondea las esquinas).

## Seguridad de los datos (formulario de Play Console)

La app no recopila nada por sí misma ni tiene permiso de internet. Lo que sí se declara es lo que
envía Google Play Services (ML Kit, el escáner y el lector de texto): datos técnicos de diagnóstico.

- ¿Recopila o comparte datos? **Sí** · ¿Encriptados en tránsito? **Sí** · ¿Forma de pedir que se
  borren? **No** (no hay cuentas ni servidores).
- **Información y rendimiento de la app → Diagnóstico:** recopilado, no compartido, no efímero,
  obligatorio, propósito **Estadísticas**.
- **ID del dispositivo u otros ID:** recopilado, no compartido, no efímero, obligatorio, propósito
  **Estadísticas**.
- Nada más: las fotos, los documentos y su texto se procesan en el celular y no se envían. El cobro
  de Pro lo hace Google Play; la app solo consulta en el celular si la suscripción está activa.
- Política de privacidad: `docs/privacidad.md` (y `docs/privacidad.html` para publicarla como
  página). Debe decir lo mismo que este formulario.

Paso a paso completo en [`publicar-en-play.md`](publicar-en-play.md).

## Ideas para videos cortos (TikTok / Reels, 15 s)

1. «Te piden copia de tu INE por los dos lados y no hay papelería cerca»: escanear frente,
   vuelta, activar «Solo para trámite» y mandarla por WhatsApp. Cerrar con «EscaneaYA».
2. «El portal del SAT dice que tu PDF pesa más de 2 MB»: elegir «SAT / IMSS» y subirlo.
3. «Nunca más copies tu CURP letra por letra»: tocar la CURP y pegarla en un formulario.
4. «Contador: deja de capturar estados de cuenta a mano»: importar el PDF, ver «Cuadra al centavo»
   y abrir el Excel.

## Gratis y Pro

| Gratis | EscaneaYA Pro |
| --- | --- |
| Escanear sin límite de páginas, tomar una foto | Estados de cuenta a Excel |
| Limpieza automática y nombres automáticos | INE y pasaporte en una hoja, marca «Solo para trámite» |
| Sin marca de agua ni anuncios | Rescatar recibos, editar páginas, firmar |
| Mandar por WhatsApp, compartir, guardar, imprimir | Texto, CURP/RFC/CLABE, Word y JPG |
| Ordenar, girar y borrar páginas | PDF ligero, importar PDF y fotos, unir y separar |
| Buscar por nombre | Buscar dentro del texto, candado |

- La lista vive en `app/src/main/kotlin/app/plainscan/pro/ProFeature.kt` y las puertas en
  `Navigation.kt`: pasar una función a gratis es quitar su `withPro(…)`.
- No pongas precios en la descripción: cambian por país y Google los muestra en la ficha.
- No agregues anuncios: necesitan el permiso de internet y romperían la promesa «ni siquiera tiene
  permiso para usar internet».
