package cn.iocoder.yudao.module.gis.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.framework.common.util.collection.CollectionUtils;
import cn.iocoder.yudao.framework.common.util.date.DateUtils;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.gis.mqtt.msg.BizMessage;
import cn.iocoder.yudao.module.gis.mqtt.msg.GisMessage;
import cn.iocoder.yudao.module.lowcode.controller.admin.online.vo.OnlineQueryReqVO;
import cn.iocoder.yudao.module.lowcode.dal.mysql.online.OnlineCodeMapper;
import cn.iocoder.yudao.module.lowcode.dto.DbDictionaryDTO;
import cn.iocoder.yudao.module.lowcode.service.online.OnlineCodeService;
import cn.iocoder.yudao.module.lowcode.util.BuildSqlUtils;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * @Auther: duke
 * @Date: 2023/2/10 08:59
 * @Description:
 */
@Slf4j
public abstract class AbsMsgHandlerService implements IMsgHandlerService {

    @Resource
    private OnlineCodeService onlineCodeService;
    @Resource
    private OnlineCodeMapper onlineCodeMapper;

    protected String deviceRealTimeTable;
    protected String deviceIdentifier = "device_identifier";
    protected String deviceHisTable;
    protected boolean createIfNotExist = false;
    @Override
    public void handlerMsg(String jsonMsg) {
        Map msgMap = JsonUtils.parseObject(jsonMsg, Map.class);
        BizMessage bizMessage = JsonUtils.parseObject(jsonMsg, BizMessage.class);
        setBizMsg(msgMap, bizMessage);
        saveMsg(bizMessage);

    }
    @Override
    public void handlerBizMsg(BizMessage bizMessage) {
        saveMsg(bizMessage);

    }

    @Override
    public void handlerMapData(Map mapData) {

    }


    protected void saveMsg(BizMessage bizMessage){


        Long deviceId = updateRealData(bizMessage);
        addData2His(deviceId,bizMessage);
    }

    protected void addData2His(Long deviceId, BizMessage bizMessage){

        //构建历史数据
        Map<String, Object> dataMap = createHisData(bizMessage, deviceId);
        //查找数据
        List<Map<String, Object>> tableMapList = findHisData(deviceId);
        //更新或保存历史数据
        try {
            //没找到
            if (CollectionUtils.isAnyEmpty(tableMapList)) {
                //需要设置开始时间
                dataMap.put("start_time",bizMessage.getTime());
                dataMap.put("name",bizMessage.getTime());
                onlineCodeService.insertData(deviceHisTable, dataMap);

            } else {
                Map<String, Object> map = tableMapList.get(0);
                boolean needCreateNewRecord;
                String timeStr = bizMessage.getTime();

                if(map.get("end_time") != null)
                {
                    String endTimeStr = String.valueOf(map.get("end_time"));
                    needCreateNewRecord = needCreateNewRecord(timeStr, endTimeStr);
                }else {
                    String startTimeStr = String.valueOf(map.get("start_time"));
                    needCreateNewRecord = needCreateNewRecord(timeStr, startTimeStr);
                }

                if(needCreateNewRecord)
                {
                    dataMap.put("start_time",bizMessage.getTime());
                    dataMap.put("name",bizMessage.getTime());
                    onlineCodeService.insertData(deviceHisTable, dataMap);
                }else {
                    dataMap.put("id", map.get("id"));
                    //设置名称,默认是开始+结束时间
                    dataMap.put("name",map.get("start_time") + " - "+ dataMap.get("end_time"));
                    onlineCodeService.updateData(deviceHisTable, dataMap, false);
                }


            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private String handleDbTime(String time) {

        if(time.contains("."))
        {
            String[] split = time.split("\\.");
            return split[0];
        }
        return time;
    }

    @NotNull
    private boolean needCreateNewRecord(String timeStr , String endTimeStr) {


        LocalDateTime dataTime = DateUtils.parse(handleDbTime(timeStr));
        LocalDateTime endTime = DateUtils.parse(handleDbTime(endTimeStr));
        Integer daySub = DateUtils.getDaySub(endTime, dataTime);
        return  daySub > 0;
    }

    protected Long updateRealData(BizMessage bizMessage) {

        Long deviceId = findOrInsert(deviceIdentifier, bizMessage.getIdentityId(), deviceRealTimeTable, bizMessage);
        //更新设备位置
        updateDeviceInfo(deviceRealTimeTable,deviceId,bizMessage);
        return deviceId;
    }

    private void updateDeviceInfo(String tableName, Long devId, BizMessage msg) {
        Map<String,Object> dataMap = addGis2Map( msg);
        dataMap.put("id",devId);
        dataMap.put("status",1);
        dataMap.put("time",msg.getTime());
        try {
            onlineCodeService.updateData(tableName, dataMap,false);
        } catch (Exception e) {
            e.printStackTrace();
        }

    }


    protected abstract void setBizMsg(Map msgMap, BizMessage bizMessage);

    private Long findOrInsert(String key, String value, String tableName, GisMessage gisMessage) {

        //获取上次绑定的放射源
        String currentRadioactive = getCurrentRadioactive(value, tableName);
        if(currentRadioactive != null)
        {
            value = currentRadioactive;
        }
        OnlineQueryReqVO onlineQueryReqVO = new OnlineQueryReqVO();
        onlineQueryReqVO.setTableName(tableName);
        Map map = new HashMap<>();
        map.put(key,value);
        onlineQueryReqVO.setQueryParamVOs(new JSONObject(map).toString());
        List<Map<String, Object>> tableMapList = onlineCodeService.queryList(onlineQueryReqVO);
        if(!CollectionUtils.isAnyEmpty(tableMapList))
        {
            return Long.valueOf(tableMapList.get(0).get("id").toString());
        }else if(createIfNotExist) {
            Map<String,Object> variables = addGis2Map( gisMessage);
            variables.put(key,value);
            try {
                return onlineCodeService.insertData(tableName,variables);
            } catch (Exception e) {
                log.error("insert data error",e);
            }
        }
        return null;

    }

    private String getCurrentRadioactive(String value, String tableName) {


        String sql  = "select c.id_radioactive from online_table_910 c where c.id_device =  (select a.id from online_table_884 a, online_table_910 b where a.last_radioactive =  '"+ value+"'  and b.id_radioactive = '"+ value+"' and a.deleted =0 and b.deleted=0) and c.deleted = 0";
        List<Map<String, Object>> dbResult = onlineCodeMapper.queryList(sql);
        if(!CollectionUtils.isAnyEmpty(dbResult))
        {
            return  dbResult.get(0).get("id_radioactive").toString();
        }
        return null;
    }

    private Map addGis2Map(GisMessage gisMessage) {

        Map map = new HashMap();
        map.put("longitude",gisMessage.getLongitude());
        map.put("latitude",gisMessage.getLatitude());
        map.put("altitude",gisMessage.getAltitude());
        return map;
    }

    private List<Map<String, Object>> findHisData(Long devId) {
        OnlineQueryReqVO onlineQueryReqVO = new OnlineQueryReqVO();
        JSONObject jsonObj = JSONUtil.createObj();
        jsonObj.set("ass_device", devId);
        onlineQueryReqVO.setTableName(deviceHisTable);
        onlineQueryReqVO.setQueryParamVOs(jsonObj.toString());
        return onlineCodeService.queryList(onlineQueryReqVO);
    }

    private Map<String, Object> createHisData(BizMessage bizMessage, Long devId) {
        Map<String, Object> gisHisData = createGisHisData(bizMessage);
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(gisHisData);
        Map<String, Object> dataMap = new HashMap<>();
        //设置关联设备
        dataMap.put("ass_device", devId);
        //设置动态表格数据
        dataMap.put("his_trace", list);
        //设置结束时间
        dataMap.put("end_time",bizMessage.getTime());
        return dataMap;
    }
    private Map<String, Object> createGisHisData(BizMessage bizMessage) {
        Map map = new HashMap();
        map.put("longitude",bizMessage.getLongitude());
        map.put("latitude",bizMessage.getLatitude());
        map.put("altitude",bizMessage.getAltitude());
        map.put("time",bizMessage.getTime());
        putCusHisData(map,bizMessage);
        return map;
    }

    protected void putCusHisData(Map map, BizMessage bizMessage){
        map.putAll(bizMessage.getData());
    }



    @Override
    public void updateGeoJson() {

        //String param =" select a.reid,a.longitude,a.latitude from online_table_829_his_trace a limit 100";
        String param = "select a.reid,a.longitude,a.latitude, a.time from " + deviceHisTable + "_his_trace a order by reid, time";
        List<Map<String, Object>> list = onlineCodeMapper.queryList(param);
        Map<String, List<Map<String, Object>>> reid = list.stream().collect(Collectors.groupingBy(e -> e.get("reid").toString()));
        reid.forEach((k, v) -> {

            if (v.size() > 1) {
                //去重
                List<Map<String, Object>> collect = v.stream()
                        .filter(distinctByKey(map -> Stream.of(map.get("longitude"), map.get("latitude")).toArray()))
                        .collect(Collectors.toList());
                //构建geoJson数据
                String data = collect.stream()
                        .filter(u -> u.get("longitude") != null && u.get("latitude") != null)
                        .map(p -> p.get("longitude") + " " + p.get("latitude")).collect(Collectors.joining(","));

                onlineCodeMapper.updateData("UPDATE " + deviceHisTable + " SET  geometry = ST_GeomFromText('LINESTRING(" + data + ")') WHERE id = " + k);

            }

        });
    }

    @Override
    public Map getHisData(Long id) {

        String subTableName = deviceHisTable+"_his_trace";
        //查询动态表格头信息
        List<DbDictionaryDTO> dynamicTableColumnList = onlineCodeService.getDynamicImportHeadMap(subTableName);
        //查询动态表格数据
        Map<String,Object> paramMap = new HashMap();
        paramMap.put("reid",id);
        String sqlStr = BuildSqlUtils.transferSubTableQuery(subTableName, paramMap);
        List<Map<String, Object>> dynamicTable = onlineCodeMapper.queryList(sqlStr);

//        List<Map<String, Object>> collect = dynamicTable.stream()
//                .filter(distinctByKey(test -> Stream.of(test.get("longitude"), test.get("latitude"), test.get("time")).toArray()))
//                .collect(Collectors.toList());

        ArrayList<Map<String, Object>> collect = dynamicTable.stream().collect(Collectors.collectingAndThen(
                Collectors.toCollection(() -> new TreeSet<>(
                        Comparator.comparing(p->p.get("longitude") + ";" + p.get("latitude")+";"+p.get("time")))), ArrayList::new));

        Map map = new HashMap();
        map.put("dynamicTableColumnList",dynamicTableColumnList);
        map.put("dynamicTable",collect);
        return map;
    }

    public static <T> Predicate<T> distinctByKey(Function<? super T, Object> keyExtractor) {
        Map<Object, Boolean> map = new ConcurrentHashMap<>();
        return t -> map.putIfAbsent(keyExtractor.apply(t), Boolean.TRUE) == null;
    }




}
