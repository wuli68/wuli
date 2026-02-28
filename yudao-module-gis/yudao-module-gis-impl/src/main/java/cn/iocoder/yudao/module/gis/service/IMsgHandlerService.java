package cn.iocoder.yudao.module.gis.service;

import cn.iocoder.yudao.module.gis.mqtt.msg.BizMessage;

import java.util.Map;

/**
 * @Auther: duke
 * @Date: 2023/2/10 08:59
 * @Description:
 */
public interface IMsgHandlerService {

    void handlerMsg(String jsonMsg);

    void initBizData();

    void handlerBizMsg(BizMessage bizMessage);

    void handlerMapData(Map mapData);

    void updateGeoJson();

    Map getHisData(Long id);
}
