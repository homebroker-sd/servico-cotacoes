package com.cryptobroker.servicocotacoes.service;

import com.cryptobroker.servicocotacoes.client.BinanceClient;
import com.cryptobroker.servicocotacoes.dto.BinanceTickerDTO;
import com.cryptobroker.servicocotacoes.dto.CotacaoResponse;
import feign.FeignException;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Mantem um snapshot imutavel das cotacoes, trocado atomicamente a cada ciclo.
 *
 * Concorrencia:
 *  - Um unico escritor (thread agendada) e N leitores (threads HTTP). Os leitores nunca bloqueiam:
 *    leem a referencia atual de um {@link AtomicReference} que aponta para um mapa imutavel
 *    (padrao copy-on-write / publicacao segura).
 *  - Os assinantes (SSE) sao notificados em outro executor para que um cliente lento nunca atrase
 *    a busca na Binance.
 *  - Simbolos invalidos (deslistados) sao removidos do lote automaticamente: a Binance rejeita o
 *    lote inteiro com HTTP 400 se um unico simbolo nao existir.
 */
@Slf4j
@Service
public class QuoteService {

    public record Snapshot(Map<String, BigDecimal> precos, Instant atualizadoEm, long versao) {
        static final Snapshot VAZIO = new Snapshot(Map.of(), Instant.EPOCH, 0);
    }

    private final BinanceClient binanceClient;
    private final AtomicReference<Snapshot> cache = new AtomicReference<>(Snapshot.VAZIO);
    private final AtomicLong versao = new AtomicLong();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
            r -> new Thread(r, "binance-poller"));
    private final ExecutorService notificador = Executors.newVirtualThreadPerTaskExecutor();
    private final List<Consumer<Snapshot>> assinantes = new CopyOnWriteArrayList<>();

    /** Simbolos ativos; volatile porque o conjunto e substituido (nunca alterado in-place). */
    private volatile Set<String> simbolosAtivos;

    @Value("${binance.symbols}")
    private String symbolsConfig;

    @Value("${binance.intervalo-ms:3000}")
    private long intervaloMs;

    @Value("${binance.validade-ms:15000}")
    private long validadeMs;

    public QuoteService(BinanceClient binanceClient) {
        this.binanceClient = binanceClient;
    }

    @PostConstruct
    public void iniciar() {
        simbolosAtivos = new LinkedHashSet<>(parseSimbolos(symbolsConfig));
        scheduler.scheduleWithFixedDelay(this::obterCotacoes, 0, intervaloMs, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void encerrar() {
        scheduler.shutdownNow();
        notificador.shutdownNow();
    }

    void obterCotacoes() {
        try {
            Map<String, BigDecimal> novoMapa = new HashMap<>();
            for (BinanceTickerDTO quote : buscarLote()) {
                novoMapa.put(quote.symbol(), quote.price());
            }
            Snapshot novo = new Snapshot(Collections.unmodifiableMap(novoMapa), Instant.now(), versao.incrementAndGet());
            cache.set(novo);
            log.debug("Cache atualizado com {} cotacoes (versao {})", novoMapa.size(), novo.versao());
            notificar(novo);
        } catch (Exception e) {
            log.warn("Erro ao buscar cotacoes na Binance (mantendo snapshot anterior): {}", e.getMessage());
        }
    }

    private List<BinanceTickerDTO> buscarLote() {
        Set<String> atuais = simbolosAtivos;
        try {
            return binanceClient.buscaCotacoes(paraJson(atuais));
        } catch (FeignException.BadRequest e) {
            // Algum simbolo foi deslistado: busca tudo, filtra e remove os invalidos do proximo lote.
            List<BinanceTickerDTO> todos = binanceClient.buscaTodasCotacoes();
            Set<String> existentes = new HashSet<>();
            todos.forEach(t -> existentes.add(t.symbol()));
            Set<String> validos = new LinkedHashSet<>(atuais);
            validos.retainAll(existentes);
            Set<String> invalidos = new LinkedHashSet<>(atuais);
            invalidos.removeAll(existentes);
            log.warn("Simbolos inexistentes na Binance removidos do lote: {}", invalidos);
            simbolosAtivos = validos;
            return todos.stream().filter(t -> validos.contains(t.symbol())).toList();
        }
    }

    private void notificar(Snapshot snapshot) {
        for (Consumer<Snapshot> assinante : assinantes) {
            notificador.execute(() -> {
                try {
                    assinante.accept(snapshot);
                } catch (Exception e) {
                    assinantes.remove(assinante);
                }
            });
        }
    }

    public Runnable assinar(Consumer<Snapshot> assinante) {
        assinantes.add(assinante);
        return () -> assinantes.remove(assinante);
    }

    public Snapshot snapshotAtual() {
        return cache.get();
    }

    public boolean desatualizado(Snapshot s) {
        return Duration.between(s.atualizadoEm(), Instant.now()).toMillis() > validadeMs;
    }

    public List<CotacaoResponse> listarTodasCotacoes() {
        Snapshot s = cache.get();
        boolean velho = desatualizado(s);
        return s.precos().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> new CotacaoResponse(e.getKey(), e.getValue(), s.atualizadoEm(), velho))
                .toList();
    }

    public CotacaoResponse buscarCotacao(String symbol) {
        String chave = symbol.trim().toUpperCase(Locale.ROOT);
        Snapshot s = cache.get();
        BigDecimal preco = s.precos().get(chave);
        if (preco == null && !chave.endsWith("USDT")) {
            chave = chave + "USDT";
            preco = s.precos().get(chave);
        }
        if (preco == null) {
            return null;
        }
        return new CotacaoResponse(chave, preco, s.atualizadoEm(), desatualizado(s));
    }

    static List<String> parseSimbolos(String config) {
        String limpo = config.replace("[", "").replace("]", "").replace("\"", "");
        return Arrays.stream(limpo.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    static String paraJson(Collection<String> simbolos) {
        StringJoiner j = new StringJoiner("\",\"", "[\"", "\"]");
        simbolos.forEach(j::add);
        return j.toString();
    }
}
