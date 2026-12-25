# Reglas de diseño de EscaneaYA

Para que cada pantalla nueva parezca de la misma app. Si algo no cabe en estas reglas, primero se
discute la regla y después se dibuja la pantalla.

## El carácter: callada

EscaneaYA es una herramienta para salir de un trámite. Es de las apps **calladas**: mucho espacio, una
cosa por pantalla, ningún adorno que no diga algo. Lo único que se permite lucir es lo que hace con el papel
de la persona. No mezcles otro carácter: ni juegos, ni caricaturas, ni degradados, ni vidrio.

## Lo que ya está decidido

| | Regla | Dónde |
| --- | --- | --- |
| Color | Tinta (`Ink`), papel, grises y **un solo acento**: la luz del escáner (`Light`). El acento marca lo que hay que tocar o lo que se está leyendo. Nada más lo lleva. | `ui/theme/Theme.kt` |
| Aviso y error | Ámbar para «revisa esto», rojo para lo que falló. Nunca de adorno. | `accents.warn`, `error` |
| Letra | Archivo para leer; Archivo ancha para títulos. Los montos, con números del mismo ancho (`tabular()`). | `ui/theme/` |
| Esquinas | 8, 10, 14, 18 y 24 dp. No inventes otras. | `AppShapes` |
| Íconos | De una línea, del color del texto, **sin cajita de color atrás**. | `res/drawable/` |
| Dibujos | Solo papel: la hoja con la esquina doblada. Sin personajes ni ilustraciones de banco. | `PaperArt` en `ui/common/Brand.kt` |
| Claro y oscuro | Toda pantalla se revisa en los dos. | `StateScreenshots` |

Los colores y tamaños se toman de ahí. Un color escrito a mano en una pantalla es un error.

## Cómo está hecha una pantalla

1. **Una acción principal**, abajo, al alcance del pulgar, con el acento. Las demás son botones sin color.
2. **Una línea** para explicar cada cosa. Si necesita dos párrafos, la pantalla está mal pensada.
3. Todo lo que se toca **responde al dedo** de inmediato.
4. La persona ve **su** papel, no un ícono que lo represente, siempre que se pueda.
5. Si un número está solo, dile qué significa: «Llevas $304.20 menos que en noviembre a estas alturas».

## Cómo habla

- Español de todos los días, de tú, con mayúscula solo al principio: «Guardar copia», no «Guardar Copia».
- Di qué pasó con sus cosas: «Guardado. Llevas $186.00 en diciembre», no «Operación exitosa».
- Un error dice **qué pasó y qué hacer**, en ese orden, y nunca culpa a la persona ni enseña un código.
- Los textos existen en español, inglés y portugués, y los que cambian por país van en `values-es-rMX`.
- No prometas lo que no se puede comprobar: ni «imposible de hackear» ni «100 % seguro».

## Los estados que nadie presume

Una pantalla no está terminada hasta tener los cinco:

| Estado | Regla |
| --- | --- |
| Vacía | Dice qué va a haber ahí y trae el botón para empezar (`NothingHere`). |
| Cargando | Se ve qué se está haciendo. Si tarda, se puede salir y el trabajo sigue. |
| Sin resultados | Repite lo que buscó y ofrece un camino: escanearlo. |
| Error | Qué pasó, qué hacer y un botón para hacerlo (`CouldNotRead`). |
| Listo | Dice el resultado con sus datos, una vez, y se quita solo. |

## El momento de lucirse

Hay **uno**: la luz que baja por la hoja de la persona mientras se lee y se detiene en lo que encontró
(`ui/look/`). Reglas: va sobre su propia foto, señala solo lo que de verdad se leyó, no dura más que la
lectura y se puede saltar. Si cada pantalla tiene su animación, ninguna se nota.

## Fuera de la app

- **Widget:** un número y un botón. Con el candado puesto, o sin Pro, el número no sale.
- **Notificaciones:** una sola, la que avisa antes de cobrar la prueba gratis. Ninguna para «que regreses».

## Cómo cobra

La pantalla de Pro vende con claridad, no con presión.

- Primero lo que la persona logra; después, planes con precio, periodo y días gratis.
- La prueba gratis se enseña día por día: hoy, el aviso y el cobro, con fechas de verdad. El aviso existe
  (`pro/Trial.kt`); si algún día se quita, se quita también de la pantalla.
- **«Seguir con el plan gratis» siempre está a la vista**, y la X también.
- Sale cuando la persona toca algo de Pro. Sin que la pida, **una sola vez en la vida**, después de su primer
  escaneo, cuando ya vio que la app le sirve, y nunca junto con un anuncio.

## Lo que no hacemos

- Rachas, premios al azar, puntos o culpa por no entrar. Un trámite se hace cuando toca.
- Relojes en cuenta regresiva, «última oportunidad», descuentos que salen al querer irse.
- Esconder cómo salir, cómo cancelar o cuánto cuesta.
- Preguntas y barras de progreso antes de dejar escanear.
- Números de usuarios, premios u opiniones que no existan.
- Copiar pantallas, íconos o textos de otra app.

## Antes de darla por terminada

- [ ] Se entiende sin leer la explicación.
- [ ] Hay una sola cosa con el acento.
- [ ] Tiene sus cinco estados, en claro y en oscuro.
- [ ] Cabe en los tres idiomas y con letra grande.
- [ ] Los botones miden al menos 48 dp y TalkBack los lee.
- [ ] No usa ningún dato real de nadie en capturas ni pruebas.
- [ ] Hay una prueba que la recorre.
