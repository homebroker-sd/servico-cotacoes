package com.cryptobroker.servicocotacoes;

import com.cryptobroker.servicocotacoes.client.BinanceClient;
import com.cryptobroker.servicocotacoes.dto.BinanceTickerDTO;
import com.cryptobroker.servicocotacoes.dto.CotacaoResponse;
import com.cryptobroker.servicocotacoes.service.QuoteService;
import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class QuoteServiceTest {

    /** Binance falsa: rejeita o lote se contiver um simbolo deslistado, como a API real faz. */
    static class BinanceFalsa implements BinanceClient {
        final AtomicInteger chamadas = new AtomicInteger();
        volatile BigDecimal btc = new BigDecimal("100000");

        @Override
        public List<BinanceTickerDTO> buscaCotacoes(String symbols) {
            chamadas.incrementAndGet();
            if (symbols.contains("MATICUSDT")) {
                Request req = Request.create(Request.HttpMethod.GET, "/api/v3/ticker/price", Map.of(), null,
                        StandardCharsets.UTF_8, null);
                throw new FeignException.BadRequest("Invalid symbol", req, null, Map.of());
            }
            return buscaTodasCotacoes();
        }

        @Override
        public List<BinanceTickerDTO> buscaTodasCotacoes() {
            return List.of(new BinanceTickerDTO("BTCUSDT", btc), new BinanceTickerDTO("ETHUSDT", new BigDecimal("4000")));
        }
    }

    private QuoteService criar(BinanceFalsa binance, String simbolos) {
        QuoteService s = new QuoteService(binance);
        ReflectionTestUtils.setField(s, "symbolsConfig", simbolos);
        ReflectionTestUtils.setField(s, "intervaloMs", 3_600_000L); // so a 1a execucao roda no teste
        ReflectionTestUtils.setField(s, "validadeMs", 15_000L);
        return s;
    }

    @Test
    void simboloDeslistadoNaoDerrubaOLote() throws Exception {
        BinanceFalsa binance = new BinanceFalsa();
        QuoteService service = criar(binance, "[\"BTCUSDT\",\"MATICUSDT\",\"ETHUSDT\"]");
        ReflectionTestUtils.invokeMethod(service, "iniciar");
        ReflectionTestUtils.invokeMethod(service, "obterCotacoes");

        CotacaoResponse btc = service.buscarCotacao("btc");
        assertNotNull(btc);
        assertEquals("BTCUSDT", btc.symbol());
        assertNull(service.buscarCotacao("MATICUSDT"));
        service.encerrar();
    }

    @Test
    void leitoresConcorrentesSempreVeemSnapshotConsistente() throws Exception {
        BinanceFalsa binance = new BinanceFalsa();
        QuoteService service = criar(binance, "[\"BTCUSDT\",\"ETHUSDT\"]");
        ReflectionTestUtils.invokeMethod(service, "iniciar");
        ReflectionTestUtils.invokeMethod(service, "obterCotacoes");

        int leitores = 200;
        ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
        CountDownLatch largada = new CountDownLatch(1);
        AtomicInteger inconsistencias = new AtomicInteger();
        List<Future<?>> tarefas = new java.util.ArrayList<>();
        for (int i = 0; i < leitores; i++) {
            tarefas.add(pool.submit(() -> {
                largada.await();
                for (int j = 0; j < 500; j++) {
                    QuoteService.Snapshot s = service.snapshotAtual();
                    if (s.precos().size() != 2) inconsistencias.incrementAndGet();
                }
                return null;
            }));
        }
        largada.countDown();
        for (int k = 0; k < 50; k++) {           // escritor trocando o snapshot durante as leituras
            binance.btc = BigDecimal.valueOf(100000 + k);
            ReflectionTestUtils.invokeMethod(service, "obterCotacoes");
        }
        for (Future<?> f : tarefas) f.get(10, TimeUnit.SECONDS);
        pool.shutdown();
        assertEquals(0, inconsistencias.get());
        service.encerrar();
    }
}
