package com.cryptobroker.servicocotacoes.service;

import com.cryptobroker.servicocotacoes.client.BinanceClient;
import com.cryptobroker.servicocotacoes.dto.BinanceTickerDTO;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Uma thread agendada busca os precos na Binance e troca o mapa inteiro de uma vez
 * (AtomicReference). As threads HTTP so leem esse mapa, que e imutavel: nunca veem
 * uma atualizacao pela metade e nunca precisam esperar um lock.
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class QuoteService {

    private final BinanceClient binanceClient;
    private final AtomicReference<Map<String, BigDecimal>> cache = new AtomicReference<>(Map.of());
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    @Value("${binance.symbols}")
    private String symbols;

    @Value("${binance.intervalo-ms:3000}")
    private long intervaloMs;

    private Set<String> simbolosDesejados;

    @PostConstruct
    public void buscaAgendada() {
        simbolosDesejados = new HashSet<>(Arrays.asList(
                symbols.replace("[", "").replace("]", "").replace("\"", "").split(",")));
        scheduler.scheduleWithFixedDelay(this::obterCotacoes, 0, intervaloMs, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void encerrar() {
        scheduler.shutdownNow();
    }

    public void obterCotacoes() {
        try {
            Map<String, BigDecimal> novoMapa = new HashMap<>();
            for (BinanceTickerDTO quote : binanceClient.buscaCotacoes()) {
                if (simbolosDesejados.contains(quote.symbol())) {
                    novoMapa.put(quote.symbol(), quote.price());
                }
            }
            cache.set(Collections.unmodifiableMap(novoMapa));
            log.debug("Cache atualizado com {} cotacoes", novoMapa.size());
        } catch (Exception e) {
            log.warn("Erro ao buscar cotacoes: {}", e.getMessage());
        }
    }

    public List<BinanceTickerDTO> listarTodasCotacoes() {
        return cache.get().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> new BinanceTickerDTO(entry.getKey(), entry.getValue()))
                .toList();
    }

    /** Aceita "BTCUSDT" ou so "BTC". */
    public BinanceTickerDTO buscarCotacao(String symbol) {
        String chave = symbol.trim().toUpperCase();
        if (!chave.endsWith("USDT")) {
            chave = chave + "USDT";
        }
        BigDecimal preco = cache.get().get(chave);
        return preco == null ? null : new BinanceTickerDTO(chave, preco);
    }
}
