package com.cryptobroker.servicocotacoes;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication
@EnableFeignClients
public class ServicoCotacoesApplication {

	public static void main(String[] args) {
		SpringApplication.run(ServicoCotacoesApplication.class, args);
	}

}
