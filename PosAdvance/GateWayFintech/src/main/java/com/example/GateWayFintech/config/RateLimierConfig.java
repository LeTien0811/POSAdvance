package com.example.GateWayFintech.config;

import java.security.Principal;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import com.example.GateWayFintech.utils.IpUtils;

import reactor.core.publisher.Mono;

@Configuration
public class RateLimierConfig {

    @Bean
    @Primary
    public KeyResolver authUserKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .map(Principal::getName)
                .switchIfEmpty(Mono.defer(() -> Mono.just(IpUtils.extractRealIp(exchange.getRequest()))));
    }
}