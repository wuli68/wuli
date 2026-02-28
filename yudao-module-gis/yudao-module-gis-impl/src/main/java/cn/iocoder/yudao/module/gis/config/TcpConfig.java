package cn.iocoder.yudao.module.gis.config;

import cn.iocoder.yudao.module.gis.service.tcp.CustomDeserializer;
import cn.iocoder.yudao.module.gis.service.tcp.CustomSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.integration.channel.DirectChannel;
import org.springframework.integration.ip.tcp.TcpInboundGateway;
import org.springframework.integration.ip.tcp.connection.TcpNetServerConnectionFactory;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;

@Configuration
public class TcpConfig {

    @Value("${tcp.server.port}")
    private int port;

    @Bean
    public TcpNetServerConnectionFactory serverConnectionFactory() {
        TcpNetServerConnectionFactory factory = new TcpNetServerConnectionFactory(port);
        factory.setSerializer(new CustomSerializer());
        factory.setDeserializer(new CustomDeserializer());
        return factory;
    }

    @Bean
    public TcpInboundGateway tcpInboundGateway() {
        TcpInboundGateway gateway = new TcpInboundGateway();
        gateway.setConnectionFactory(serverConnectionFactory());
        gateway.setRequestChannel(inputChannel());
        gateway.setReplyChannel(replyChannel());  // Add this line to set the reply channel
        return gateway;
    }

    @Bean
    public MessageChannel inputChannel() {
        return new DirectChannel();
    }

    @Bean
    public MessageChannel replyChannel() {  // Define a reply channel
        return new DirectChannel();
    }

}

