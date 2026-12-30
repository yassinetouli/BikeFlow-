package com.ecom.serviceflotte.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SagaRabbitConfig {
    @Bean
    TopicExchange sagaExchange() {
        return new TopicExchange("bikeflow.saga", true, false);
    }

    @Bean
    SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory,
            @Qualifier("sagaJsonMessageConverter") MessageConverter messageConverter) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setMessageConverter(messageConverter);
        return factory;
    }

    @Bean
    MessageConverter sagaJsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }

    @Bean Queue flotteUserValidated() { return new Queue("saga.service-flotte.user.validated", true); }
    @Bean Queue flotteRentalCancelled() { return new Queue("saga.service-flotte.rental.cancelled", true); }

    @Bean Binding bindingFlotteUserValidated(TopicExchange sagaExchange, Queue flotteUserValidated) {
        return BindingBuilder.bind(flotteUserValidated).to(sagaExchange).with("user.validated");
    }
    @Bean Binding bindingFlotteRentalCancelled(TopicExchange sagaExchange, Queue flotteRentalCancelled) {
        return BindingBuilder.bind(flotteRentalCancelled).to(sagaExchange).with("rental.cancelled");
    }
}
