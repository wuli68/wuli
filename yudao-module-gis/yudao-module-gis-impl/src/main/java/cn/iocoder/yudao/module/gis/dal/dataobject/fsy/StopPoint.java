package cn.iocoder.yudao.module.gis.dal.dataobject.fsy;

import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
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

import java.util.Date;

@TableName("online_table_tmpl_xxxxx")   // online_table_1110_fd_stop_points
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StopPoint extends  BaseDO {
    @TableId
    private Long id;
    private String reid;
    private Double latitude;
    private Double longitude;
    private Date starttime;
    private Date endtime;
    private Long duration;
    private String detailaddress;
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
}

