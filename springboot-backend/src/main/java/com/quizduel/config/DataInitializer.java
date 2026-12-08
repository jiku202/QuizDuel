package com.quizduel.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import com.quizduel.service.DemoDataService;
import com.quizduel.service.TopicService;

/** Runs once at startup, after the schema exists. */
@Component
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final DemoDataService demo;
    private final TopicService topics;
    private final boolean seedDemo;

    public DataInitializer(DemoDataService demo, TopicService topics, @Value("${app.seed-demo-data}") boolean seedDemo) {
        this.demo = demo;
        this.topics = topics;
        this.seedDemo = seedDemo;
    }

    @Override
    public void run(ApplicationArguments args) {
        demo.ensureDefaultBadges();
        if (seedDemo && demo.seedDemoData()) {
            log.info("Seeded demo data. Teacher login: teacher@school.edu.ph / password123 (join code MABINI)");
        }
        topics.backfill(); // questions/topics from before topics could be in several sections

    }
}
