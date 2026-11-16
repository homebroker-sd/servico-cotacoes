package com.cryptobroker.servicocotacoes.dto;

import java.math.BigDecimal;

public record BinanceTickerDTO(String symbol, BigDecimal price) { }
