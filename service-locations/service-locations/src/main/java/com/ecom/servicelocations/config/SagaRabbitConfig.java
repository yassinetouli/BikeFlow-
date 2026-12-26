package com.ecom.servicelocations.config;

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
    public static final String EXCHANGE = "bikeflow.saga";

    @Bean
    TopicExchange sagaExchange() {
        return new TopicExchange(EXCHANGE, true, false);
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

    @Bean Queue locationsUserValidated() { return new Queue("saga.service-locations.user.validated", true); }
    @Bean Queue locationsUserRejected() { return new Queue("saga.service-locations.user.rejected", true); }
    @Bean Queue locationsVehicleReserved() { return new Queue("saga.service-locations.vehicle.reserved", true); }
    @Bean Queue locationsVehicleRejected() { return new Queue("saga.service-locations.vehicle.rejected", true); }
    @Bean Queue locationsRentalCancelled() { return new Queue("saga.service-locations.rental.cancelled", true); }

    @Bean Binding bindingLocationsUserValidated(TopicExchange sagaExchange, Queue locationsUserValidated) {
        return BindingBuilder.bind(locationsUserValidated).to(sagaExchange).with("user.validated");
    }
    @Bean Binding bindingLocationsUserRejected(TopicExchange sagaExchange, Queue locationsUserRejected) {
        return BindingBuilder.bind(locationsUserRejected).to(sagaExchange).with("user.rejected");
    }
    @Bean Binding bindingLocationsVehicleReserved(TopicExchange sagaExchange, Queue locationsVehicleReserved) {
        return BindingBuilder.bind(locationsVehicleReserved).to(sagaExchange).with("vehicle.reserved");
    }
    @Bean Binding bindingLocationsVehicleRejected(TopicExchange sagaExchange, Queue locationsVehicleRejected) {
        return BindingBuilder.bind(locationsVehicleRejected).to(sagaExchange).with("vehicle.rejected");
    }
    @Bean Binding bindingLocationsRentalCancelled(TopicExchange sagaExchange, Queue locationsRentalCancelled) {
        return BindingBuilder.bind(locationsRentalCancelled).to(sagaExchange).with("rental.cancelled");
    }
}
