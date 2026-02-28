package com.xlingdata.plugin.diagnosis.service.realtimemonitor;



import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.websocket.*;
import javax.websocket.server.ServerEndpoint;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 统一地址的设备故障状态 WebSocket 服务
 */
@ServerEndpoint("/socket/diagnosis/monitor")
@Component
@Slf4j
public class DiagnosisWebSocketServer {

    /** 当前连接会话 */
    private Session session;

    /** 所有连接实例（线程安全） */
    private static final CopyOnWriteArraySet<DiagnosisWebSocketServer> webSocketSet = new CopyOnWriteArraySet<>();

    /** 当前在线连接数 */
    private static int onlineCount = 0;

    @OnOpen
    public void onOpen(Session session) {
        this.session = session;
        webSocketSet.add(this);
        addOnlineCount();
        log.info("【Diagnosis WS】连接成功，当前在线：{}", getOnlineCount());

        try {
            sendMessage("diagnosis socket connected");

            // 发送最新特征数据
            Map<String, Object> featureData = DiagnosisWebSocketSender.getLatestFeatureData();
            if (featureData != null) {
                sendMessage(featureData);
                log.info("🔄 已向新连接推送最新特征数据");
            }

            // 发送最新故障状态
            Map<String, Object> faultState = DiagnosisWebSocketSender.getLatestFaultState();
            if (faultState != null) {
                sendMessage(faultState);
                log.info("🔄 已向新连接推送最新故障状态");
            }

        } catch (IOException e) {
            log.error("【Diagnosis WS】发送连接初始化数据失败", e);
        }
    }


    @OnClose
    public void onClose() {
        webSocketSet.remove(this);
        subOnlineCount();
        log.info("【Diagnosis WS】连接关闭，当前在线：{}", getOnlineCount());
    }

    @OnMessage
    public void onMessage(String message, Session session) {
        log.info("【Diagnosis WS】收到客户端消息：{}", message);
        // 可选：处理客户端消息
    }

    @OnError
    public void onError(Session session, Throwable error) {
        log.error("【Diagnosis WS】发生错误：{}", error.getMessage(), error);
    }

    private void sendMessage(Object message) throws IOException {
        this.session.getBasicRemote().sendText(JSONObject.toJSONString(message));
    }

    /**
     * 向所有客户端广播消息
     */
    public static void broadcast(Object message) {
        for (DiagnosisWebSocketServer item : webSocketSet) {
            try {
                item.sendMessage(message);
            } catch (IOException e) {
                log.warn("【Diagnosis WS】推送失败，连接已失效：{}", e.getMessage());
            }
        }
    }

    /** 在线人数控制方法 */
    public static synchronized int getOnlineCount() {
        return onlineCount;
    }

    public static synchronized void addOnlineCount() {
        DiagnosisWebSocketServer.onlineCount++;
    }

    public static synchronized void subOnlineCount() {
        DiagnosisWebSocketServer.onlineCount--;
    }
}
