package com.example.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

/** Starts the full application context so the integration step always runs at least one test. */
@SpringBootTest
class ApplicationContextIT {

    @Autowired
    ApplicationContext context;

    @Test
    void contextStarts() {
        assertThat(context.getBeansOfType(AssistantApplication.class)).hasSize(1);
    }
}
