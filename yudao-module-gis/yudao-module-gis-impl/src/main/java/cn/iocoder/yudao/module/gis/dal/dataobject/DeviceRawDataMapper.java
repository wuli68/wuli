package cn.iocoder.yudao.module.gis.dal.dataobject;

import cn.iocoder.yudao.module.gis.dal.dataobject.fsy.DeviceRawData;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface DeviceRawDataMapper extends BaseMapper<DeviceRawData> {

}
