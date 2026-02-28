package cn.iocoder.yudao.module.gis.dal.dataobject;

import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.DeviceRawData;
import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.ManagedDevice;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ManagedDeviceMapper extends BaseMapper<ManagedDevice> {

}
