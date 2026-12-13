package com.cryptobroker.servicocotacoes.controller;

import com.cryptobroker.servicocotacoes.dto.CotacaoResponse;
import com.cryptobroker.servicocotacoes.service.QuoteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/quotes")
@RequiredArgsConstructor
public class QuoteController {

    private final QuoteService quoteService;

    @GetMapping
    public ResponseEntity<List<CotacaoResponse>> listarCotacoes() {
        return ResponseEntity.ok(quoteService.listarTodasCotacoes());
    }

    @GetMapping("/{symbol}")
    public ResponseEntity<CotacaoResponse> buscarPorSimbolo(@PathVariable String symbol) {
        CotacaoResponse cotacao = quoteService.buscarCotacao(symbol);
        if (cotacao == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(cotacao);
    }

    /**
     * Stream de cotacoes (Server-Sent Events): cada snapshot novo e empurrado para todos os clientes
     * conectados (publish/subscribe), sem que o front precise ficar fazendo polling.
     */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() throws IOException {
        SseEmitter emitter = new SseEmitter(0L);
        // SseEmitter nao e thread-safe para envios simultaneos: serializamos com o proprio emitter.
        Runnable cancelar = quoteService.assinar(snapshot -> {
            synchronized (emitter) {
                try {
                    emitter.send(SseEmitter.event().name("cotacoes").id(Long.toString(snapshot.versao()))
                            .data(quoteService.listarTodasCotacoes(), MediaType.APPLICATION_JSON));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
        });
        emitter.onCompletion(cancelar);
        emitter.onTimeout(cancelar);
        emitter.onError(e -> cancelar.run());
        synchronized (emitter) {
            emitter.send(SseEmitter.event().name("cotacoes")
                    .data(quoteService.listarTodasCotacoes(), MediaType.APPLICATION_JSON));
        }
        return emitter;
    }
}
