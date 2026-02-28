package cn.iocoder.yudao.module.gis.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.integration.ip.tcp.connection.TcpConnectionCloseEvent;
import org.springframework.integration.ip.tcp.connection.TcpConnectionOpenEvent;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class TcpConnectionEventListener {

    @EventListener
    public void handleTcpConnectionOpenEvent(TcpConnectionOpenEvent event) {
       log.info("New connection established: " + event.getConnectionId());
        // Additional logic for new connection...
    }

    @EventListener
    public void handleTcpConnectionCloseEvent(TcpConnectionCloseEvent event) {
        log.info("Connection closed: " + event.getConnectionId());
        // Additional logic for connection closure...
    }

    // You can add listeners for other TcpConnectionEvent subclasses if needed.
}
