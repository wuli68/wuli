package cn.iocoder.yudao.module.gis.dal.dataobject.fsy;


import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import cn.iocoder.yudao.module.gis.controller.vo.FsyLocationVO;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.*;

import java.util.Date;

import static cn.iocoder.yudao.module.gis.dal.dataobject.fsy.DeviceTrajectoryData.ROBOT_UPDATE_FLAG;

@TableName("online_table_tmpl_xxxxx")  // online_table_1111 需要动态映射的通用表名 与TmplTableNameHandler中一致
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceRawData extends BaseDO {

    /**
     * 编号
     */
    @TableId(type = IdType.AUTO)
    private Long id;
    /**
     * 国家编码
     */
    private String fdTagNumber;


    private String fdSourceIdNumberStr;


    /**
     * 经度
     */
    private Double fdLongitude;

    /**
     * 纬度
     */
    private Double fdLatitude;


    private Double fdAltitude;
    /**
     * 剂量率
     */
    private Double fdDoseRate;

    /**
     * 电池电量
     */
    private Double fdBatteryLevel;

    /**
     * 采集时间
     */
    private String fdCollectionTime;

    private Integer gpsStatus;

    private Integer antiTamperSwitchStatus;

    private String dataPacket;
    /**
     * 轨迹id
     */
    private String trailId;

    /**
     * 租户id
     */
    private Long tenantId;


    public static DeviceRawData fromFsyLocationVO(FsyLocationVO fsyLocationVO) {
        DeviceRawData deviceRawData = new DeviceRawData();
        deviceRawData.setFdTagNumber(fsyLocationVO.getBindDevId());
        deviceRawData.setFdLatitude(fsyLocationVO.getLatitude());
        deviceRawData.setFdLongitude(fsyLocationVO.getLongitude());
        deviceRawData.setFdAltitude(fsyLocationVO.getAltitude());
        deviceRawData.setFdDoseRate(fsyLocationVO.getDoseValue());
        deviceRawData.setFdBatteryLevel(fsyLocationVO.getBattery());
        deviceRawData.setFdCollectionTime(fsyLocationVO.getCreateTime());
        deviceRawData.setGpsStatus(fsyLocationVO.getGpsStatus());
        deviceRawData.setAntiTamperSwitchStatus(fsyLocationVO.getAntiTamperSwitchStatus());
        deviceRawData.setDataPacket(fsyLocationVO.getDataPacket());
        return deviceRawData;
    }

    public void addSystemDefaultValue(Long tenantId ,Long userId) {
        if(userId==null){
            userId=440L;
        }
        setTenantId(tenantId);
        setCreateTime(new Date() );
        setUpdateTime( new Date());
        setCreator(String.valueOf(userId));
        setUpdater(String.valueOf(userId));
        setDeleted(false) ;
    }
}

