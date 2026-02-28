package cn.iocoder.yudao.module.gis.dal.dataobject.fsy;
import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.*;
import com.baomidou.mybatisplus.extension.activerecord.Model;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Date;

import static cn.iocoder.yudao.module.gis.dal.dataobject.fsy.DeviceTrajectoryData.ROBOT_UPDATE_FLAG;

/**
 * 放射源信息 DO
 */
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName(value = "online_table_tmpl_xxxxx")
public class ManagedDevice extends BaseDO {

    /**
     * 编号
     */
    @TableId(type = IdType.AUTO)
    private Long id;
    /**
     * 国家编码
     */
    private String name;

    private String bindDevId;
    /**
     * 核素名称
     */
    private String nameRadioactive;
    /**
     * 静止时间间隔
     */
    private String timeStill;
    /**
     * 运动时间间隔
     */
    private String timeGo;
    /**
     * 判断报警时间间隔
     */
    private String timeAlarm;
    /**
     * 是否跨省
     */
    private String acrossProvince;
    /**
     * 更新时间
     */
    private Date time;

    private Date collectTime;

    private Double speed;

    private boolean isStopStatus;
    /**
     * 状态
     */
    private String status;
    /**
     * 经度
     */
    private Double longitude;
    /**
     * 纬度
     */
    private Double latitude;
    /**
     * 高度
     */
    private Double altitude;
    /**
     * 租户id
     */
    private Long tenantId;
    /**
     * 剂量率(µSv/h)
     */
    private Double radioRate;
    /**
     * 电量
     */
    private Double electricity;

    private String idDevice;

    private String deviceIdentifier;


    private String tamperStatus;

    private String storeStatus;

    private String gpsStatus;

    public void addSystemDefaultValue(Long tenantId ,Long userId) {
        setTenantId(tenantId);
        setCreateTime(new Date() );
        setUpdateTime( new Date());
        setCreator(String.valueOf(userId));
        setUpdater(String.valueOf(userId));
        setDeleted(false) ;
    }

}
