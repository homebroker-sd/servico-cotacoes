package com.cryptobroker.servicocotacoes.client;


import com.cryptobroker.servicocotacoes.dto.BinanceTickerDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "binance-client", url = "https://api.binance.com")
public interface BinanceClient {

    @GetMapping("/api/v3/ticker/price")
    List<BinanceTickerDTO> buscaCotacoes(@RequestParam("symbols") String symbols);
}
