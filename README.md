# SAAP
Sistema de Acompañamiento Académico Personalizado

Proyecto de tesis de Ingeniería en Informática (Universidad del CEMA). Ver `CLAUDE.md` y `docs/` para la especificación completa.

## Puesta en marcha

```
docker compose up -d                      # levanta PostgreSQL, MongoDB y Qdrant (corpus del RAG)
cd backend && mvn spring-boot:run         # backend en :8080
cd frontend && npm install && npm run dev # frontend en :5173
```

Copiar `.env.example` a `.env` y completar los valores antes de levantar el backend.
