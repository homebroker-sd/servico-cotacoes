package com.cryptobroker.servicocotacoes.controller;


import com.cryptobroker.servicocotacoes.dto.BinanceTickerDTO;
import com.cryptobroker.servicocotacoes.service.QuoteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/quotes")
@RequiredArgsConstructor
public class QuoteController {

    private final QuoteService quoteService;

    @GetMapping
    public ResponseEntity<List<BinanceTickerDTO>> listarCotacoes() {
        return ResponseEntity.ok(quoteService.listarTodasCotacoes());
    }

    @GetMapping("/{symbol}")
    public ResponseEntity<BinanceTickerDTO> buscarPorSimbolo(@PathVariable String symbol) {
        BinanceTickerDTO cotacao = quoteService.buscarCotacao(symbol);
        if (cotacao == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(cotacao);
    }
}
