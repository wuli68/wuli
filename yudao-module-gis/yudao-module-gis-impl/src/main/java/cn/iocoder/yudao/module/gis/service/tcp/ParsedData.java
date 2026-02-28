package cn.iocoder.yudao.module.gis.service.tcp;

import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import lombok.Data;

@Data
public class ParsedData {

    public String timestamp;
    public byte protocolVersion;
    public String deviceId;
    public byte sequenceNumber;
    public byte command;
    public Object data; // This will hold different types of parsed data based on the command
}
