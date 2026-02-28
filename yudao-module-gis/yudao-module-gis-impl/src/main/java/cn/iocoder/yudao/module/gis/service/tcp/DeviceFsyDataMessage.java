package cn.iocoder.yudao.module.gis.service.tcp;

import cn.iocoder.yudao.framework.mq.core.stream.AbstractStreamMessage;
import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class DeviceFsyDataMessage extends AbstractStreamMessage {

    protected Long tenantId=169L;

    protected FsyLocationVO fsyLocationVO;
    @Override
    public String getStreamKey() {
        return "system.device.fsy.data.msg";
    }
}
