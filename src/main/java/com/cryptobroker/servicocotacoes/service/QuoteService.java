package com.cryptobroker.servicocotacoes.service;


import com.cryptobroker.servicocotacoes.client.BinanceClient;
import com.cryptobroker.servicocotacoes.dto.BinanceTickerDTO;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
@RequiredArgsConstructor
@Service
public class QuoteService {

    private final BinanceClient binanceClient;
    private final AtomicReference<Map<String, BigDecimal>> cache = new AtomicReference<>(Map.of());
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    @Value("${binance.symbols}")
    private String symbols;


    public void obterCotacoes(){
        try {
            Map<String, BigDecimal> novoMapa = new HashMap<>();
            List<BinanceTickerDTO> cotacoes = binanceClient.buscaCotacoes(symbols);

            for(BinanceTickerDTO quote : cotacoes)
                novoMapa.put(quote.symbol(), quote.price());

            cache.set(Collections.unmodifiableMap(novoMapa));
            log.info("Cache atualizado com {} cotações", cache.get().size());
        }catch (Exception e){
            log.info("Erro ao buscar cotações: {}", e.getMessage());
        }

    }

    @PostConstruct
    public void buscaAgendada(){
        scheduler.scheduleWithFixedDelay(this::obterCotacoes, 0, 2, TimeUnit.SECONDS);
    }

    public List<BinanceTickerDTO> listarTodasCotacoes() {
        return cache.get().entrySet().stream()
                .map(entry -> new BinanceTickerDTO(entry.getKey(), entry.getValue()))
                .toList();
    }

    public BinanceTickerDTO buscarCotacao(String symbol) {
        String chave = symbol.trim().toUpperCase();
        BigDecimal preco = cache.get().get(chave);

        if (preco == null) {
            return null;
        }
        return new BinanceTickerDTO(chave, preco);
    }


}
