package cn.iocoder.yudao.module.gis.dal.dataobject;

import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.DeviceTrajectoryData;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.TracePoint;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;

import java.util.List;
@Mapper
public interface TracePointMapper extends BaseMapper<TracePoint> {
}
