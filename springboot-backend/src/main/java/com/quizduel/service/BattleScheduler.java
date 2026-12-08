package com.quizduel.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Repeating battles: once a minute, sections that repeat on today's weekday get today's round of battles
 * (once per day). It runs early in the day, so students see the battle ahead of its battle time.
 */
@Component
public class BattleScheduler {

    private static final Logger log = LoggerFactory.getLogger(BattleScheduler.class);

    private final BattleService battles;

    public BattleScheduler(BattleService battles) {
        this.battles = battles;
    }

    @Scheduled(initialDelay = 10_000, fixedDelay = 60_000)
    public void run() {
        try {
            int n = battles.generateScheduled();
            if (n > 0) log.info("Generated repeating battles for {} section(s)", n);
        } catch (RuntimeException e) {
            log.warn("Repeating battles failed: {}", e.getMessage());
        }
    }
}
