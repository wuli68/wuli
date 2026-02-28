package cn.iocoder.yudao.module.gis.mqtt.msg;

import lombok.Data;

import java.util.Map;

/**
 * @Auther: Duke
 * @Date: 2022/12/10 10:09
 * @Description:
 */
@Data
public class BizMessage extends GisMessage {
    /**
     * 业务唯一标识id
     */
    private String identityId;
    /**
     * 业务其他属性
     */
    private Map<String,Object> data;

    private String time;
}
