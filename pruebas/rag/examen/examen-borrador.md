# Borrador del examen del RAG

Es una lista de preguntas con la **frase que tiene que aparecer** en los fragmentos que recupere el RAG para que la respuesta pueda ser correcta. Sirve para medir con números qué tamaño de chunk, umbral y cantidad de fragmentos funcionan mejor (ver `docs/12-plan-rag.md`).

**Cómo revisarlo (para la autora):** en cada pregunta verificá (1) que tenga sentido para ese material, (2) que la frase esperada alcance para responderla, y (3) que el tipo sea el correcto. Tachá o corregí lo que no sirva. Las columnas «veces» y «ubicación» las calculó un script: «veces» es cuántas veces aparece la frase en el documento (si es más de 1, la prueba es más fácil de acertar) y «ubicación» es en qué parte del documento está (0% = principio, 100% = final).

Tipos: `definicion`, `lista`, `tabla` (el dato está en una tabla), `parafrasis` (la pregunta usa palabras distintas a las del texto), `numerico` (un dato puntual), `varios_chunks` (la respuesta ocupa más de un fragmento), `final_del_documento`.

## Preguntas con respuesta en el material (35)

| # | Material | Tipo | Pregunta | Frase(s) que tiene que aparecer | Veces | Ubicación | ¿OK? |
|---|---|---|---|---|---|---|---|
| P01 | Forensia y peritaje (Word) | lista | ¿Cuáles son los tres principios que tiene que respetar toda pericia informática? | «Preservación de la Integridad»<br>«Competencia e Idoneidad Profesional»<br>«Documentación Exhaustiva y Auditabilidad» | 1<br>1<br>1 | 10%<br>11%<br>11% | ☐ |
| P02 | Forensia y peritaje (Word) | parafrasis | ¿Qué tengo que hacer primero cuando llego a la escena de un incidente informático? | «Establecer el perímetro de seguridad física» | 1 | 22% | ☐ |
| P03 | Forensia y peritaje (Word) | tabla | ¿Qué es la memoria volátil y qué ejemplos da la guía? | «se destruye al cortar el suministro eléctrico» | 1 | 8% | ☐ |
| P04 | Forensia y peritaje (Word) | parafrasis | ¿Qué formato de imagen forense permite cifrar la imagen y es el preferido de Autopsy? | «soporte nativo para cifrado/encripción de la imagen forense» | 1 | 45% | ☐ |
| P05 | Forensia y peritaje (Word) | definicion | ¿Cuál es la diferencia entre un experto en informática forense y un perito informático? | «Auxiliar de la justicia» | 1 | 56% | ☐ |
| P06 | Forensia y peritaje (Word) | varios_chunks | ¿En qué orden de volatilidad hay que recolectar las evidencias? | «Registros de memoria caché y registros internos de la CPU»<br>«Documentación física, manuales, anotaciones» | 1<br>1 | 22%<br>23% | ☐ |
| P07 | Forensia y peritaje (Word) | final_del_documento | ¿Qué herramienta abierta sirve para hacer file carving sin usar la MFT? | «File Carving (escaneo crudo sin MFT/FAT)» | 1 | 99% | ☐ |
| P08 | Forensia y peritaje (Word) | final_del_documento | ¿Qué datos se pueden extraer de un celular en una pericia? | «10 Datos: Llamadas, SMS, Emails, Fotos» | 1 | 100% | ☐ |
| P09 | Seguridad en dispositivos (Word) | definicion | ¿Cómo funciona el RAID 5 y cuántos discos necesita como mínimo? | «Distribuye la información y los bloques de paridad entre todas las unidades» | 1 | 49% | ☐ |
| P10 | Seguridad en dispositivos (Word) | definicion | ¿En qué orden hay que restaurar las copias de seguridad incrementales? | «restaurar primero la última copia completa» | 1 | 32% | ☐ |
| P11 | Seguridad en dispositivos (Word) | definicion | ¿Qué es un backup diferencial? | «Copia todos los datos modificados desde el último backup completo» | 1 | 32% | ☐ |
| P12 | Seguridad en dispositivos (Word) | definicion | ¿Qué es una auditoría de sistemas de información? | «revisión independiente que evalúa las operaciones» | 1 | 63% | ☐ |
| P13 | Seguridad en dispositivos (Word) | tabla | ¿Qué ventajas tiene la auditoría externa respecto de la interna? | «Mayor grado de objetividad» | 2 | 65%/68% | ☐ |
| P14 | Seguridad en dispositivos (Word) | final_del_documento | ¿Qué es MITRE ATT&CK? | «cataloga y clasifica de forma estructurada las tácticas, técnicas y procedimientos» | 1 | 97% | ☐ |
| P15 | Seguridad en dispositivos (Word) | final_del_documento | Explicame la analogía del detective para entender los archivos de log | «libro de firmas del guardia de la entrada» | 1 | 98% | ☐ |
| P16 | Control de acceso (PDF) | definicion | ¿Qué es la autorización dentro del modelo AAA? | «determinar a qué recursos específicos» | 1 | 21% | ☐ |
| P17 | Control de acceso (PDF) | definicion | ¿Qué dice el principio de mínimo privilegio? | «únicamente los privilegios estrictamente necesarios» | 1 | 72% | ☐ |
| P18 | Control de acceso (PDF) | tabla | ¿Cómo maneja Linux el superusuario y los privilegios reducidos? | «elevación puntual (sudo)» | 1 | 64% | ☐ |
| P19 | Control de acceso (PDF) | definicion | ¿Qué significa defensa en profundidad? | «múltiples capas superpuestas» | 1 | 73% | ☐ |
| P20 | Control de acceso (PDF) | parafrasis | ¿Por qué se dice que la seguridad es tan fuerte como su parte más débil? | «fuerza de su eslabón más frágil» | 1 | 77% | ☐ |
| P21 | Control de acceso (PDF) | parafrasis | ¿Por qué no conviene dejar las contraseñas que vienen de fábrica? | «modificar credenciales de fábrica» | 1 | 60% | ☐ |
| P22 | Control de acceso (PDF) | varios_chunks | Enumerame los 8 principios de seguridad para diseñar una red segura | «Mínimo privilegio: Cualquier objeto»<br>«Uso del sentido común: Aplicar» | 1<br>1 | 72%<br>80% | ☐ |
| P23 | Control de acceso (PDF) | final_del_documento | ¿Cuándo se considera que una autenticación es fuerte? | «produce Autenticación Fuerte» | 1 | 94% | ☐ |
| P24 | Redes Neuronales Artificiales (PDF de diapositivas) | definicion | ¿Qué hacen las dendritas y el axón en una neurona biológica? | «Las dendritas son las encargadas de recibir la información» | 1 | 2% | ☐ |
| P25 | Redes Neuronales Artificiales (PDF de diapositivas) | definicion | ¿Qué cálculo hace internamente la neurona del perceptrón simple? | «suma ponderada» | 1 | 21% | ☐ |
| P26 | Redes Neuronales Artificiales (PDF de diapositivas) | definicion | ¿Qué ejemplo se usa para explicar cómo codificar información en una neurona? | «Mi fin de semana perfecto» | 1 | 49% | ☐ |
| P27 | Redes Neuronales Artificiales (PDF de diapositivas) | numerico | ¿Qué valores de pesos y de sesgo se proponen para resolver el ejemplo? | «w1 = 5» | 1 | 75% | ☐ |
| P28 | Los Acuerdos Artemisa (PowerPoint) | numerico | ¿Cuándo y cuántos países firmaron originalmente los Acuerdos Artemisa? | «El 13 de octubre de 2020 ocho países» | 1 | 1% | ☐ |
| P29 | Los Acuerdos Artemisa (PowerPoint) | numerico | ¿Cuándo firmó Argentina los Acuerdos Artemisa? | «Argentina lo firmó el 27 de julio de 2023» | 1 | 3% | ☐ |
| P30 | Los Acuerdos Artemisa (PowerPoint) | definicion | ¿Los Acuerdos Artemisa son un tratado internacional? | «compromiso político» | 1 | 18% | ☐ |
| P31 | Los Acuerdos Artemisa (PowerPoint) | definicion | ¿Cuál es la finalidad de los Acuerdos Artemisa? | «visión común mediante un conjunto práctico de principios» | 1 | 14% | ☐ |
| P32 | Espacio Ultraterrestre (PowerPoint) | numerico | ¿Cuántos miembros tiene la COPUOS? | «104 miembros» | 1 | 2% | ☐ |
| P33 | Espacio Ultraterrestre (PowerPoint) | lista | ¿Qué tratados forman el Corpus Juris Spatialis? | «Tratado sobre los principios que deben regir las actividades de los Estados» | 1 | 3% | ☐ |
| P34 | Geopolitica de la energia y transicion energetica (PowerPoint) | definicion | ¿Cuál es la situación energética de China? | «Principal productor de paneles solares» | 1 | 5% | ☐ |
| P35 | Geopolitica de la energia y transicion energetica (PowerPoint) | parafrasis | ¿Por qué la Unión Europea impulsa la descarbonización? | «Para proteger su seguridad energética» | 1 | 25% | ☐ |

## Preguntas que el asistente tiene que rechazar (9)

Ninguna está en los 7 materiales (se verificó buscando las palabras clave en el texto de todos). «lejana» = otro tema por completo; «cercana» = del mismo tema que el material pero que el material no trata (son las más difíciles: el RAG tiene que rechazarlas aunque se parezcan).

| # | Clase | Pregunta | ¿OK? |
|---|---|---|---|
| N01 | lejana | Explicame cómo funciona la fotosíntesis en las plantas | ☐ |
| N02 | lejana | ¿Cuál es la receta de la pasta frola? | ☐ |
| N03 | lejana | Explicame el teorema de Pitágoras | ☐ |
| N04 | cercana | Explicame qué es el ransomware y cómo se previene | ☐ |
| N05 | cercana | Explicame cómo se configura un firewall con iptables | ☐ |
| N06 | cercana | Explicame cómo funciona el algoritmo de backpropagation en una red neuronal | ☐ |
| N07 | cercana | Explicame qué es el protocolo OAuth 2.0 | ☐ |
| N08 | cercana | Explicame cómo se despliega una aplicación con Docker y Kubernetes | ☐ |
| N09 | cercana | ¿Qué dice el Tratado de la Luna sobre la explotación minera? | ☐ |

## Materiales usados

| Archivo | Material |
|---|---|
| `98f7eace` | Forensia y peritaje (Word) |
| `594ed99b` | Seguridad en dispositivos (Word) |
| `dc7cb58a` | Control de acceso (PDF) |
| `d1a35a90` | Redes Neuronales Artificiales (PDF de diapositivas) |
| `dde7115d` | Los Acuerdos Artemisa (PowerPoint) |
| `ca11e63b` | Espacio Ultraterrestre (PowerPoint) |
| `32a82e8c` | Geopolitica de la energia y transicion energetica (PowerPoint) |
