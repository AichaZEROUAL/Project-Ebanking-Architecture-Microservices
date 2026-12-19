package org.aichazeroual.creditservice.outbox;

import org.aichazeroual.creditservice.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class KafkaConfig {

    // created if missing (docker compose already creates them); one partition keeps the order of all events
    @Bean
    NewTopic creditCreatedTopic() {
        return TopicBuilder.name(Topics.CREATED).partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic creditDecidedTopic() {
        return TopicBuilder.name(Topics.DECIDED).partitions(1).replicas(1).build();
    }
}
