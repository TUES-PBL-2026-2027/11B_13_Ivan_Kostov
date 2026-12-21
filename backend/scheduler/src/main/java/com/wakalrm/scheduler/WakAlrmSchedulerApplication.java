package com.wakalrm.scheduler;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class WakAlrmSchedulerApplication {

    public static void main(String[] args) {
        SpringApplication.run(WakAlrmSchedulerApplication.class, args);
    }
}
