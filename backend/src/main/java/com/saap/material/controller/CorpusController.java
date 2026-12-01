package com.saap.material.controller;

import com.saap.material.dto.CorpusResponse;
import com.saap.material.service.CorpusService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Corpus de conocimiento: resumen de lo que el estudiante agrego (el alta y la baja de cada
// material estan en MaterialController: POST y DELETE /api/materiales/{id}/indexar).
@RestController
@RequestMapping("/api/corpus")
public class CorpusController {

    private final CorpusService corpusService;

    public CorpusController(CorpusService corpusService) {
        this.corpusService = corpusService;
    }

    @GetMapping
    public CorpusResponse resumen(@AuthenticationPrincipal Integer usuarioId) {
        return corpusService.resumen(usuarioId);
    }
}
