package com.scxd.gig.application.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class EndpointConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer());

    @Test
    void loadsSharedAddressConfiguration() {
        contextRunner.run(context -> {
            var env = context.getEnvironment();
            assertThat(env.getRequiredProperty("gig.android.api-base-url")).startsWith("https://");
            assertThat(env.getRequiredProperty("spring.datasource.url"))
                    .startsWith("jdbc:mysql://" + env.getRequiredProperty("gig.database.address") + "/");
        });
    }

    @Test
    void usesSelectedMysqlAddressWithoutChangingSchema() {
        contextRunner.withPropertyValues("gig.database.address=localhost:3308").run(context ->
                assertThat(context.getEnvironment().getRequiredProperty("spring.datasource.url"))
                        .startsWith("jdbc:mysql://localhost:3308/workshop?"));
    }
}
