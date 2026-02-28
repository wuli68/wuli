package cn.iocoder.yudao.module.gis.service.device;

import cn.iocoder.yudao.framework.mq.core.stream.AbstractStreamMessage;
import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;
import java.util.Map;

@Data
@EqualsAndHashCode(callSuper = true)
public class DeviceDataMessage extends AbstractStreamMessage {

    protected Long tenantId=169L;

    protected List<Map<String,Object>> dataList;
    @Override
    public String getStreamKey() {
        return "system.device.data.msg";
    }
}
