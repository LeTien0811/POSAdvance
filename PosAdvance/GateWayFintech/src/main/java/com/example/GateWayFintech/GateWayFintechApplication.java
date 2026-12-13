package com.example.GateWayFintech;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@SpringBootApplication
@EnableDiscoveryClient
public class GateWayFintechApplication {

	public static void main(String[] args) {
		SpringApplication.run(GateWayFintechApplication.class, args);
	}

}
