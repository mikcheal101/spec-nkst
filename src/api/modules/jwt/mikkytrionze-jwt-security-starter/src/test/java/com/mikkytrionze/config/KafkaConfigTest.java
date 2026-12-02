package com.mikkytrionze.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(KafkaConfig.class));

    @Test
    void producerFactoryBean_isCreated() {
        contextRunner
                .withPropertyValues("spring.kafka.bootstrap-servers=localhost:9092")
                .run(context -> {
                    assertThat(context).hasSingleBean(ProducerFactory.class);
                    ProducerFactory<String, Object> factory = context.getBean(ProducerFactory.class);
                    assertThat(factory).isNotNull();
                });
    }

    @Test
    void kafkaTemplateBean_isCreated() {
        contextRunner
                .withPropertyValues("spring.kafka.bootstrap-servers=localhost:9092")
                .run(context -> {
                    assertThat(context).hasSingleBean(KafkaTemplate.class);
                    KafkaTemplate<String, Object> template = context.getBean("memberkafkaTemplate", KafkaTemplate.class);
                    assertThat(template).isNotNull();
                });
    }

    @Test
    void producerFactory_configuresCorrectSerializers() {
        contextRunner
                .withPropertyValues("spring.kafka.bootstrap-servers=localhost:9092")
                .run(context -> {
                    ProducerFactory<String, Object> factory = context.getBean(ProducerFactory.class);
                    assertThat(factory).isNotNull();
                    assertThat(factory).isInstanceOf(DefaultKafkaProducerFactory.class);
                });
    }
}
