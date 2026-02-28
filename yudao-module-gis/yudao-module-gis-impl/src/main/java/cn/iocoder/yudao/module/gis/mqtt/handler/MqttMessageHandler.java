//package cn.iocoder.yudao.module.gis.mqtt.handler;
//
//import cn.hutool.json.JSONObject;
//import cn.hutool.json.JSONUtil;
//import cn.iocoder.yudao.framework.common.util.collection.CollectionUtils;
//import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
//import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
//import cn.iocoder.yudao.module.gis.mqtt.msg.BizMessage;
//import cn.iocoder.yudao.module.gis.mqtt.msg.GisMessage;
//import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
//import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.SocketShowVO;
//import cn.iocoder.yudao.module.lowcode.server.WebSocketServer;
//import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
//import lombok.extern.log4j.Log4j2;
//import org.jetbrains.annotations.NotNull;
//import org.springframework.beans.factory.annotation.Autowired;
//import org.springframework.integration.annotation.ServiceActivator;
//import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
//import org.springframework.messaging.Message;
//import org.springframework.messaging.MessageHandler;
//import org.springframework.messaging.MessagingException;
//import org.springframework.stereotype.Component;
//
//import javax.annotation.PostConstruct;
//import javax.annotation.Resource;
//import java.util.ArrayList;
//import java.util.HashMap;
//import java.util.List;
//import java.util.Map;
//
///**
// * <p>描述:配置channel1消息处理 </p>
// *
// * @author duke
// */
//@Log4j2
//@Component
//public class MqttMessageHandler implements MessageHandler {
//
//	/**
//	 * 自动注入规则：${channelName}MqttChannelAdapter
//	 */
//	@Autowired
//	private MqttPahoMessageDrivenChannelAdapter channel1MqttChannelAdapter;
//
//	@Resource
//	private OnlineCodeService onlineCodeService;
//
//	@PostConstruct
//	private void addFailEvent() {
//		channel1MqttChannelAdapter.setApplicationEventPublisher((event) -> {
//			log.error("失败事件 {}", event);
//		});
//	}
//
//	@ServiceActivator(inputChannel = "channel1")
//	@Override
//	public void handleMessage(Message<?> message) throws MessagingException {
//		log.info("收到消息---{}", message);
//		Map msgMap = JsonUtils.parseObject(message.getPayload().toString(), Map.class);
//		BizMessage bizMessage = JsonUtils.parseObject(message.getPayload().toString(), BizMessage.class);
//		setBizMsg(msgMap, bizMessage);
//		TenantContextHolder.setTenantId(147L);
//		String deviceCode = bizMessage.getIdentityId();
//		String voyageName = bizMessage.getData().get("information").toString();
//		Long devId = findOrInsert("device_identifier", deviceCode, "online_table_824", bizMessage);
//		Long voyageId = findOrInsert("name", voyageName, "online_table_830", bizMessage);
//
//
//		//更新设备位置
//		updateDeviceInfo("online_table_824",devId,bizMessage);
//
//		//发送websocket消息
//        msgMap.put("device_identifier",deviceCode);
//        sendMseToWebSocket(msgMap,deviceCode);
//
//		//构建历史数据
//		Map<String, Object> dataMap = createHisData(bizMessage, devId, voyageId);
//		//查找数据
//		List<Map<String, Object>> tableMapList = findHisData(devId, voyageId);
//
//        //更新或保存历史数据
//		try {
//			if (CollectionUtils.isAnyEmpty(tableMapList)) {
//				onlineCodeService.insertData("online_table_829", dataMap);
//
//			} else {
//				Map<String, Object> map = tableMapList.get(0);
//				dataMap.put("id", map.get("id"));
//				onlineCodeService.updateData("online_table_829", dataMap, false);
//			}
//
//		} catch (Exception e) {
//			e.printStackTrace();
//		}
//
//	}
//
//	private void updateDeviceInfo(String tableName, Long devId, BizMessage msg) {
//		Map<String,Object> dataMap = addGis2Map( msg);
//		dataMap.put("id",devId);
//		dataMap.put("name",msg.getIdentityId());
//		dataMap.put("status",1);
//		try {
//			onlineCodeService.updateData(tableName, dataMap,false);
//		} catch (Exception e) {
//			e.printStackTrace();
//		}
//
//	}
//
//	private List<Map<String, Object>> findHisData(Long devId, Long voyageId) {
//		OnlineQueryReqVO onlineQueryReqVO = new OnlineQueryReqVO();
//		JSONObject jsonObj = JSONUtil.createObj();
//		jsonObj.set("device_voyage", voyageId);
//		jsonObj.set("ass_device", devId);
//		onlineQueryReqVO.setTableName("online_table_829");
//		onlineQueryReqVO.setQueryParamVOs(jsonObj.toString());
//		return onlineCodeService.queryList(onlineQueryReqVO);
//	}
//
//	@NotNull
//	private Map<String, Object> createHisData(BizMessage bizMessage, Long devId, Long voyageId) {
//		Map<String, Object> gisData = createInsertData(bizMessage);
//		List<Map<String, Object>> list = new ArrayList<>();
//		list.add(gisData);
//		Map<String, Object> dataMap = new HashMap<>();
//		dataMap.put("device_voyage", voyageId);
//		dataMap.put("ass_device", devId);
//		dataMap.put("his_trace", list);
//		return dataMap;
//	}
//
//	private void setBizMsg(Map msgMap, BizMessage bizMessage) {
//
//		bizMessage.setIdentityId(msgMap.get("gliderName").toString());
//		bizMessage.setTime(msgMap.get("dateTime").toString());
//		bizMessage.setData(msgMap);
//	}
//
//
//	private Map<String, Object> createInsertData(BizMessage bizMessage) {
//		Map map = new HashMap();
//		map.put("longitude",bizMessage.getLongitude());
//		map.put("latitude",bizMessage.getLatitude());
//		map.put("altitude",bizMessage.getAltitude());
//		map.put("time",bizMessage.getTime());
//		return map;
//	}
//
//	private Long findOrInsert(String key, String value, String tableName, GisMessage gisMessage) {
//
//		OnlineQueryReqVO onlineQueryReqVO = new OnlineQueryReqVO();
//		onlineQueryReqVO.setTableName(tableName);
//		Map map = new HashMap<>();
//		map.put(key,value);
//		onlineQueryReqVO.setQueryParamVOs(new JSONObject(map).toString());
//		List<Map<String, Object>> tableMapList = onlineCodeService.queryList(onlineQueryReqVO);
//		if(!CollectionUtils.isAnyEmpty(tableMapList))
//		{
//			return Long.valueOf(tableMapList.get(0).get("id").toString());
//		}else {
//			Map<String,Object> variables = addGis2Map( gisMessage);
//			variables.put(key,value);
//			try {
//				return onlineCodeService.insertData(tableName,variables);
//			} catch (Exception e) {
//				return null;
//			}
//		}
//	}
//
//	private Map addGis2Map(GisMessage gisMessage) {
//
//		Map map = new HashMap();
//		map.put("longitude",gisMessage.getLongitude());
//		map.put("latitude",gisMessage.getLatitude());
//		map.put("altitude",gisMessage.getAltitude());
//		return map;
//	}
//
//
//    private void sendMseToWebSocket(Map map,String deviceCode){
//        try {
//            WebSocketServer.sendInfo(map, deviceCode);
//        }catch (Exception e) {
//            log.error("webSocket出错！", e.getMessage());
//        }
//    }
//
//}
