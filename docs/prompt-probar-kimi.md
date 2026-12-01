# Prompt para probar la integración real con Kimi

Usar este prompt **cuando la API key ya esté en el `.env`** (ver «Qué necesito de la autora» en la Etapa 5 de `ESTADO.md`). Copiar y pegar en una sesión nueva de Claude Code, en la raíz del repo.

---

Ya tengo la API key de Kimi cargada en el `.env` de la raíz del repo (`SAAP_KIMI_API_KEY`). No la pegues ni la imprimas en ningún mensaje, log, archivo ni comando. Mi cuenta es de la región: [INTERNACIONAL o CHINA] y quiero usar el modelo: [kimi-k2.6 o kimi-k3].

Contexto: leé `CLAUDE.md`, `docs/ESTADO.md` (sección «Etapa 5») y `docs/07-decisiones-y-pendientes.md`. La Etapa 5 está construida y probada sin la API real; falta validar la integración con Kimi y dejarla funcionando bien. Respetá las reglas de `CLAUDE.md` (tests nunca llaman a la API real, los fallbacks tienen que seguir funcionando, código simple y comentado en español).

Qué hacer, en orden:
1. Verificar la conexión: `python scripts/probar_kimi.py` y `python scripts/probar_kimi.py --modelos`. Si falla (401, saldo, región, modelo), diagnosticar y decirme qué cambiar en el `.env`.
2. Levantar Docker, backend (proveedor `kimi`) y frontend. Confirmar que `GET /api/agente/estado` dice `disponible: true` y sin `ultimoError`.
3. Probar con la IA real los tres casos de uso, con el usuario `estudiante.prueba@mail.com` y con usuarios temporales `@saap.test`:
   - CU-05 (chat): armar un plan, ajustar con «el martes no puedo», «tengo tiempo libre el sábado de 10 a 14», consultar datos («¿cuándo es mi próximo parcial?»), pedir un resumen, frases ambiguas o con errores de ortografía, y preguntas de contenido o pedir que resuelva una tarea (tiene que rechazarlas amablemente y no tocar nada).
   - CU-06: provocar un desvío (sesiones vencidas sin marcar, por SQL) y verificar que la alerta se redacta con IA (`generada_con_ia = true`) y que el scheduler la genera solo. Verificar también el reintento de redacción de las alertas básicas.
   - CU-10: generar el resumen del dashboard y revisar que las cifras que dice la IA coincidan con las del dashboard (no tiene que inventar datos).
4. Revisar la calidad de lo que devuelve Kimi: que el JSON sea válido, que la intención sea la correcta, la latencia (si tarda más de unos 10 s, evaluar `thinking`/`reasoning_effort`, `max_completion_tokens` y los timeouts), y el uso de tokens. Si `kimi-k2.6` rechaza algún parámetro (`thinking`, `response_format`), ajustar `KimiAgenteIA`.
5. Ajustar los prompts de `PromptsAgente` y lo que haga falta para que funcione bien, agregando o actualizando tests con servidor HTTP local (sin llamar a la API real). Mostrame ejemplos reales de respuestas antes y después de cada ajuste.
6. Probar los fallbacks otra vez apagando la IA (key vacía o inválida): chat → planificador automático, alerta → reglas, resumen → dashboard.
7. Cerrar: `mvn verify` y `npm run build` en verde, limpiar los datos temporales `@saap.test` (sin tocar el usuario de pruebas ni los datos reales), actualizar `docs/ESTADO.md` (Etapa 5: marcar la integración real como probada, con la tabla de escenarios y las limitaciones) y `docs/07` (pendientes 2 y 7), y explicarme en pocas líneas qué cambiaste y por qué.

Si necesitás que haga algo yo (cargar saldo, cambiar de región, etc.), decímelo claro y pará hasta que te avise.
