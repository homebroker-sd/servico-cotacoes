package com.cryptobroker.servicocotacoes.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Mantem os campos {@code symbol} e {@code price} (compativeis com o formato anterior) e acrescenta
 * quando o valor foi obtido e se esta desatualizado (Binance fora do ar, por exemplo).
 */
public record CotacaoResponse(String symbol, BigDecimal price, Instant atualizadoEm, boolean desatualizada) { }
