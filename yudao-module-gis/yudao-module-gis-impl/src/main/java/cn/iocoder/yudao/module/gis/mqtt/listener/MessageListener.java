package cn.iocoder.yudao.module.gis.mqtt.listener;

import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.MqttMessage;

/**
 * @Auther: Duke
 * @Date: 2022/12/10 10:36
 * @Description:
 */
@Slf4j
public class MessageListener implements IMqttMessageListener {

    /**
     * 处理消息
     * @param topic 主题
     * @param mqttMessage 消息
     */
    @Override
    public void messageArrived(String topic, MqttMessage mqttMessage) throws Exception {
        log.info(String.format("MQTT: 订阅主题[%s]发来消息[%s]", topic, new String(mqttMessage.getPayload())));
    }

//    public static void main(String[] args) {
//        //订阅主题test01, 使用MessageListener来处理它的消息
//        MqttUtil.subscribe("test01", new MessageListener());
//    }

}
