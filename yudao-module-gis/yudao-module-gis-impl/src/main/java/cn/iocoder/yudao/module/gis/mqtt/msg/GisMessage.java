package cn.iocoder.yudao.module.gis.mqtt.msg;

import lombok.Data;

/**
 * @Auther: duke
 * @Date: 2022/12/7 16:57
 * @Description:
 */
@Data
public class GisMessage extends LowcodeInfo {
    /**
     * 经度
     */
    private Double longitude;
    /**
     * 纬度
     */
    private Double latitude;
    /**
     * 海拔
     */
    private Double altitude;
}
