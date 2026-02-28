package cn.iocoder.yudao.module.gis.dal.dataobject.fsy;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;

import java.util.Date;

import static cn.iocoder.yudao.module.gis.dal.dataobject.fsy.DeviceTrajectoryData.ROBOT_UPDATE_FLAG;
import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;


@TableName("online_table_tmpl_xxxxx")  //online_table_1110_his_trace
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TracePoint extends BaseDO implements Cloneable{
    @TableId
    private Long id;
    private String reid;
    private Double longitude;
    private Double latitude;
    private Double altitude;
    private Date time;
    private Double speed;
    private String trailId;
    private Long tenantId;

    // getters and setters
    public void addSystemDefaultValue(Long tenantId ,Long userId) {
        setTenantId(tenantId);
        setCreateTime(new Date() );
        setUpdateTime( new Date());
        setCreator(String.valueOf(userId));
        setUpdater(String.valueOf(userId));
        setDeleted(false) ;
    }

    @Override
    public TracePoint clone() {
        TracePoint tracePoint = new TracePoint();
        tracePoint.setTime((Date) this.time.clone());
        tracePoint.setReid(this.reid);
        tracePoint.setLongitude(this.longitude);
        tracePoint.setLatitude(this.latitude);
        tracePoint.setAltitude(this.altitude);
        tracePoint.setSpeed(this.speed);
        tracePoint.setTrailId(this.trailId);
        tracePoint.setTenantId(this.tenantId);
        tracePoint.setCreateTime(this.getCreateTime());
        tracePoint.setUpdateTime(this.getUpdateTime());
        return tracePoint;
    }
}
