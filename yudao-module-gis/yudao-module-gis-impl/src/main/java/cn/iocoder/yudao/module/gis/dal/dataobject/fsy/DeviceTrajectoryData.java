package cn.iocoder.yudao.module.gis.dal.dataobject.fsy;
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

@TableName("online_table_tmpl_xxxxx")   //online_table_1110
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceTrajectoryData extends BaseDO {
    public static final String ROBOT_UPDATE_FLAG = "ROBOT";
    public static final String USER_UPDATE_FLAG = "USER";

    @TableId
    private Long id;
    private String name;
    private java.sql.Date createdate;
    private String deviceId;
    private String assDevice;
    private String geojson;
    private String isStopStatus;
    private String hisTrace;
    private String fdStopPoints;
    private String trailId;
    private Long tenantId;

    public void addSystemDefaultValue(Long tenantId ,Long userId) {
        setTenantId(tenantId);
        setCreateTime(new Date() );
        setUpdateTime( new Date());
        setCreator(String.valueOf(userId));
        setUpdater(String.valueOf(userId));
        setDeleted(false) ;
    }
}
