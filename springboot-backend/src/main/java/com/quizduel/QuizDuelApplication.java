package com.quizduel;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class QuizDuelApplication {
    public static void main(String[] args) {
        SpringApplication.run(QuizDuelApplication.class, args);
    }
}
