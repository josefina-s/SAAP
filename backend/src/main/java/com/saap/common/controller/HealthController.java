package com.saap.common.controller;

import com.mongodb.client.MongoClient;
import com.saap.material.rag.AlmacenVectorial;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.LinkedHashMap;
import java.util.Map;

// CU "GET /api/health": chequea que el backend este arriba y que pueda
// conectarse a PostgreSQL, a MongoDB y a la base vectorial Qdrant. Lo usa el frontend
// en el arranque para confirmar que las partes estan funcionando juntas. Si Qdrant no
// responde, el estado sigue siendo OK: el sistema funciona y solo el corpus queda sin uso.
@RestController
public class HealthController {

    private final DataSource dataSource;
    private final MongoClient mongoClient;
    private final AlmacenVectorial almacenVectorial;

    public HealthController(DataSource dataSource, MongoClient mongoClient, AlmacenVectorial almacenVectorial) {
        this.dataSource = dataSource;
        this.mongoClient = mongoClient;
        this.almacenVectorial = almacenVectorial;
    }

    @GetMapping("/api/health")
    public Map<String, Object> health() {
        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("estado", "OK");
        resultado.put("postgres", chequearPostgres());
        resultado.put("mongo", chequearMongo());
        resultado.put("qdrant", almacenVectorial.disponible());
        return resultado;
    }

    private boolean chequearPostgres() {
        try (Connection conexion = dataSource.getConnection()) {
            return conexion.isValid(2);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean chequearMongo() {
        try {
            mongoClient.listDatabaseNames().first();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
