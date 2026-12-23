package com.wakalrm.api.challenges;

import com.wakalrm.core.challenge.ChallengeFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ChallengeConfig {

    @Bean
    public ChallengeFactory challengeFactory() {
        return ChallengeFactory.defaultFactory();
    }
}
