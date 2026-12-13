package com.cryptobroker.servicocotacoes.client;

import com.cryptobroker.servicocotacoes.dto.BinanceTickerDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

@FeignClient(name = "binance-client", url = "${binance.url:https://api.binance.com}")
public interface BinanceClient {

    /**
     * Busca o preco de todos os pares e filtramos depois. Pedir uma lista de simbolos com
     * "?symbols=" falha inteira (HTTP 400) se um unico simbolo tiver sido deslistado.
     */
    @GetMapping("/api/v3/ticker/price")
    List<BinanceTickerDTO> buscaCotacoes();
}
