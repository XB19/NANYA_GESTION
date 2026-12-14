package com.nanya.gestion;

import com.nanya.gestion.config.DatabaseBootstrap;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@EnableJpaAuditing(auditorAwareRef = "auditorAware")
@EnableScheduling
public class NanyaApplication {

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(NanyaApplication.class);
        app.addListeners(new DatabaseBootstrap());
        app.run(args);
    }
}
