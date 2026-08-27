package com.scxd.gig.security.config;


import com.fasterxml.jackson.databind.ObjectMapper;

import com.scxd.gig.security.authentication.mixin.AuthorityMixin;
import com.scxd.gig.security.authentication.mixin.HashSetMixIn;
import com.scxd.gig.security.authentication.mixin.LongMixin;
import com.scxd.gig.security.authentication.mixin.UserPrincipalMixIn;
import com.scxd.gig.security.authentication.role.domain.Authority;
import com.scxd.gig.security.authentication.user.domain.UserPrincipal;
import com.scxd.gig.security.session.AuthorizationHeaderHttpSessionResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.security.jackson2.SecurityJackson2Modules;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisIndexedHttpSession;
import org.springframework.session.security.SpringSessionBackedSessionRegistry;
import org.springframework.session.web.http.HttpSessionIdResolver;

import java.time.Duration;
import java.util.HashSet;


@EnableRedisIndexedHttpSession(redisNamespace = "kbm:session", maxInactiveIntervalInSeconds = 3600)
@Configuration
public class SessionConfig {


    @Bean
    public SpringSessionBackedSessionRegistry<RedisIndexedSessionRepository.RedisSession> sessionRegistry(RedisIndexedSessionRepository sessionRepository,
                                                                                                          @Value("${server.servlet.session.timeout:1h}") Duration timeout) {
        sessionRepository.setDefaultMaxInactiveInterval(timeout);
        return new SpringSessionBackedSessionRegistry<>(sessionRepository);
    }

    @Bean
    public HttpSessionSecurityContextRepository httpSessionSecurityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean(name = "springSessionDefaultRedisSerializer")
    public RedisSerializer<Object> springSessionDefaultRedisSerializer() {
        ObjectMapper objectMapper = new Jackson2ObjectMapperBuilder().mixIn(UserPrincipal.class,
                        UserPrincipalMixIn.class)
                .mixIn(Long.class, LongMixin.class)
                .mixIn(Authority.class, AuthorityMixin.class)
                .mixIn(HashSet.class, HashSetMixIn.class)
                .build();
        objectMapper.registerModules(SecurityJackson2Modules.getModules(getClass().getClassLoader()));
        return new GenericJackson2JsonRedisSerializer(objectMapper);
    }

    @Bean
    public HttpSessionIdResolver httpSessionIdResolver() {
        return new AuthorizationHeaderHttpSessionResolver();
    }

    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

}
