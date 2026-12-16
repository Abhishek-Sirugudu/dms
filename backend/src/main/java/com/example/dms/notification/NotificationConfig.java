package com.example.dms.notification;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "app.messaging.rabbitmq", name = "enabled", havingValue = "true")
class NotificationConfig {

    @Bean
    DirectExchange notificationDlx(@Value("${app.queue.notifications}") String queueName) {
        return new DirectExchange(queueName + ".dlx");
    }

    @Bean
    Queue notificationDlq(@Value("${app.queue.notifications}") String queueName) {
        return QueueBuilder.durable(queueName + ".dlq").build();
    }

    @Bean
    Binding notificationDlqBinding(
        Queue notificationDlq,
        DirectExchange notificationDlx,
        @Value("${app.queue.notifications}") String queueName
    ) {
        return BindingBuilder.bind(notificationDlq).to(notificationDlx).with(queueName + ".dlq");
    }

    @Bean
    Queue queue(@Value("${app.queue.notifications}") String queueName) {
        return QueueBuilder.durable(queueName)
            .withArgument("x-dead-letter-exchange", queueName + ".dlx")
            .withArgument("x-dead-letter-routing-key", queueName + ".dlq")
            .build();
    }

    @Bean
    MessageConverter notificationMessageConverter() {
        return new Jackson2JsonMessageConverter("com.example.dms.notification");
    }
}
