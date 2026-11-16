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
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
@RequiredArgsConstructor
@Service
public class QuoteService {

    private final BinanceClient binanceClient;
    private final AtomicReference<Map<String, BigDecimal>> cache = new AtomicReference<>(Map.of());

    @Value("${binance.symbols}")
    private String symbols;

    @PostConstruct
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
}
