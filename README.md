# SAAP
Sistema de Acompañamiento Académico Personalizado

Proyecto de tesis de Ingeniería en Informática (Universidad del CEMA).
Autora: María Josefina Sillero. Director de tesis: Gastón Addati.

Plataforma web que genera y adapta automáticamente el plan de estudio de un estudiante universitario y lo acompaña con un asistente de IA. Más detalle en `docs/01-vision-y-alcance.md`.

## Qué necesitás instalar
- Java 21 y Maven
- Node.js y npm
- Docker (con Docker Compose)
- Python 3 (solo para los scripts de datos de demo y las pruebas)

## Puesta en marcha
1. Copiar `.env.example` a `.env` (en la raíz). Con los valores por defecto alcanza para desarrollo local; ver «Claves de IA» más abajo.
2. Levantar las bases de datos (PostgreSQL, MongoDB y Qdrant):
   ```
   docker compose up -d
   ```
3. Backend, en una terminal (queda en `http://localhost:8080`). Al arrancar aplica solo las migraciones de la base:
   ```
   cd backend && mvn spring-boot:run
   ```
4. Frontend, en otra terminal (queda en `http://localhost:5173`):
   ```
   cd frontend && npm install && npm run dev
   ```
5. Abrir `http://localhost:5173` y registrar un usuario, o cargar los datos de demo (siguiente sección).

## Datos de demo
Con el backend y Docker levantados:
```
python scripts/datos_de_prueba.py
```
Crea el usuario `estudiante.prueba@mail.com` (contraseña `Prueba2026!`) con materias, un plan de estudio, sesiones, alertas y material de estudio. Se puede volver a correr cuantas veces haga falta: borra y recrea ese usuario.

## Claves de IA (opcionales)
La app funciona sin claves, con el asistente simulado (reglas, sin IA). Para usar la IA real, completar en `.env`:

| Variable | Para qué |
|---|---|
| `SAAP_KIMI_API_KEY` | Asistente conversacional (API de Kimi, Moonshot AI) |
| `SAAP_OPENAI_API_KEY` | Embeddings de la búsqueda en el material (RAG) |

Sin ellas, poner en `.env` `SAAP_AGENTE_PROVEEDOR=simulado` y `SAAP_RAG_EMBEDDINGS=simulado`. Con el asistente simulado, el planificador automático, las métricas y las alertas siguen funcionando. Para probar la conexión con Kimi: `python scripts/probar_kimi.py`.

**Seguridad:** el valor de `SAAP_JWT_SECRET` del ejemplo es solo para desarrollo; cambiarlo por uno propio.

## Comandos útiles
```
cd backend && mvn verify                    # compila y corre los tests
cd frontend && npm run build                # compila el frontend
python pruebas/api/ejecutar.py              # casos de prueba contra la API real (ver pruebas/README.md)
```

## Estructura
- `backend/`: Spring Boot (Java 21), API REST bajo `/api`
- `frontend/`: React con Vite
- `docs/`: especificación, casos de uso, modelo de datos, arquitectura y guion de la demo
- `scripts/`, `pruebas/`: datos de demo y pruebas
- `uploads/`: archivos subidos por los usuarios (no se versiona)
