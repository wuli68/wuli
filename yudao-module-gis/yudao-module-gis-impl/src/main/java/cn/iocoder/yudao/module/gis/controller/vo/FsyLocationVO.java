package cn.iocoder.yudao.module.gis.controller.vo;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotEmpty;
import java.util.Objects;

/**
 * @Auther: duke
 * @Date: 2023/2/22 13:24
 * @Description:
 */
@ApiModel("GIS信息 - 上报放射源GIS Request VO")
@Data
public class FsyLocationVO {
        private Long id;
        @ApiModelProperty(value = "绑定设备ID", required = true, example = "0409IR008072")
        private String bindDevId;
//        @ApiModelProperty(value = "核素国家编码", example = "0409IR008072")
//        private String code;
        @ApiModelProperty(value = "北纬，小数点后保留5位有效数字", required = true, example = "39.77476")


        private Double latitude;
        @ApiModelProperty(value = "东经，小数点后保留5位有效数字", required = true, example = "116.49918")
        private Double longitude;
        @ApiModelProperty(value = "东经，小数点后保留5位有效数字", required = true, example = "485.49918")

        private Double altitude;
        @ApiModelProperty(value = "剂量率值,上报时，检测移动源周围环境的剂量率值单位", example = "0.24")
        private Double doseValue;
        @ApiModelProperty(value = "电池电量,1-100（如：30；单位：%）", example = "30")
        private Double battery;
        @ApiModelProperty(value = "数据采集时间", required = true, example = "2019-01-01 13:01:01")

        private String createTime;
        @ApiModelProperty(value = "GPS 状态", required = true, example = "表明当前GPS数据是否有效。0x00：无效，0x01：有效")

        private Integer gpsStatus;
        @ApiModelProperty(value = "防拆开关状态", required = true, example = "0x01—开关打开（模块被拆）0x02—开关关闭（模块未拆）")

        private Integer antiTamperSwitchStatus;

        private String dataPacket;
        @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FsyLocationVO that = (FsyLocationVO) o;
        return Objects.equals(bindDevId, that.bindDevId) && Objects.equals(latitude, that.latitude) && Objects.equals(longitude, that.longitude) && Objects.equals(doseValue, that.doseValue) && Objects.equals(battery, that.battery) && Objects.equals(createTime, that.createTime);
    }

    @Override
    public int hashCode() {
        return Objects.hash(bindDevId, latitude, longitude, doseValue, battery, createTime);
    }
}
