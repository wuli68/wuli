package cn.iocoder.yudao.module.gis.service.tcp;

import cn.iocoder.yudao.framework.mq.core.RedisMQTemplate;
import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.nio.charset.StandardCharsets;

@Slf4j
@Component
public class RadioProtocolService {

    @Resource
    private RedisMQTemplate redisMQTemplate;


    @ServiceActivator(inputChannel = "inputChannel", outputChannel = "replyChannel")
    public byte[] handleAndRespondMessage(byte[] requestPayload) {
        String receivedData = new String(requestPayload, StandardCharsets.UTF_8);
        log.info("Received data: {}", receivedData);

        ProtocolParser parser = new ProtocolParser();
        ParsedData parsedData = parser.parse(requestPayload);

        if (parsedData != null) {
            log.info("Parsed command: {}", parsedData.getCommand());
            log.info("Parsed data: {}", parsedData.getData());
            DeviceFsyDataMessage deviceDataMessage=new DeviceFsyDataMessage();
            deviceDataMessage.setFsyLocationVO((FsyLocationVO) parsedData.getData());
            redisMQTemplate.send(deviceDataMessage);
        } else {
            log.warn("Failed to parse received data.");
        }

        ProtocolResponder responder = new ProtocolResponder();
        byte[] response = responder.generateConfirmationResponse(parsedData.command,parsedData);

        String responseData = new String(response, StandardCharsets.UTF_8);
        log.info("Generated response for cmd "+ parsedData.command+", response length: "+ response.length);

        return response;
    }

    // ... [Include the ProtocolParser and ProtocolResponder classes here] ...
}
