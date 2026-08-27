package com.scxd.gig.security.config;


import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.Set;

@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "security.permit")
public class SecurityUriPermissionConfig {

    private Set<String> publicUris;
    private Set<String> authenticatedUris;
    private Set<String> heartbeatUris;
}
