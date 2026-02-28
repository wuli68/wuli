package com.xlingdata.plugin.diagnosis.service.storage;

import cn.iocoder.yudao.framework.dict.core.dto.DictDataRespDTO;
import cn.iocoder.yudao.framework.dict.core.util.DictFrameworkUtils;
import com.alibaba.fastjson.JSON;
import lombok.extern.slf4j.Slf4j;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.memory.RootAllocator;
import org.apache.arrow.vector.BigIntVector;
import org.apache.arrow.vector.Float8Vector;
import org.apache.arrow.vector.complex.ListVector;
import org.apache.arrow.vector.complex.impl.UnionListWriter;
import org.apache.arrow.vector.ipc.ArrowStreamReader;
import org.apache.arrow.vector.ipc.ArrowStreamWriter;
import org.apache.arrow.vector.types.FloatingPointPrecision;
import org.apache.arrow.vector.types.pojo.ArrowType;
import org.apache.arrow.vector.types.pojo.FieldType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.SeekableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;


import java.util.List;
import java.util.Map;


import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.VarCharVector;
import org.apache.arrow.vector.ipc.ArrowFileWriter;
import org.apache.arrow.vector.types.pojo.Field;
import org.apache.arrow.vector.types.pojo.Schema;

import javax.annotation.PreDestroy;

import static com.xlingdata.plugin.diagnosis.common.contant.DiagnosisConfig.DIAGNOSIS_SYS_ROOT_CONFIG;
import static com.xlingdata.plugin.diagnosis.common.contant.DiagnosisConfig.PROCESS_DATA_DIR_CONFIG;


@Slf4j
@Service
public class FileStorageServiceImpl implements FileStorageService {

    private String dataRootPath;

    private final DateTimeFormatter YEAR_MONTH_FORMAT = DateTimeFormatter.ofPattern("yyyyMM");

    private final DateTimeFormatter DATE_HOUR_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHH");
    private final DateTimeFormatter MYSQL_DATETIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");


    @PreDestroy
    public void shutdown() {
        log.info("🧹 正在关闭所有 Arrow Stream Writer...");
        streamWriterManager.closeAll();
    }


    @Scheduled(fixedDelay = 10 * 60 * 1000) // 每 10 分钟清理一次
    public void cleanIdleArrowWriters() {
        streamWriterManager.closeIdleWriters();
    }


    @Autowired
    private  ArrowStreamWriterManager streamWriterManager;

    @Override
    public Map<String, Object> parsedAndSaveArrowFile(Path originalFilePath,
                                                      List<Map<String, Object>> dataSets,
                                                      String sourceType) {
        try {
            // 1. 提取设备及通道元信息
            Map<String, Object> metaInfo = extractDeviceMeta(originalFilePath, dataSets, sourceType);
            String deviceName = String.valueOf(metaInfo.get("device_name"));
            String deviceId = String.valueOf(metaInfo.get("device_id"));
            LocalDateTime collectTime = (LocalDateTime) metaInfo.get("collect_time");

            // 2. 提取通道信息（后续特征计算使用），不含业务特征，仅物理分组/测点映射等
            List<Map<String, Object>> channelMetaList = extractChannelMeta(dataSets);
            log.info("已提取通道元信息 {} 条", channelMetaList.size());

            // 3. 将通道数据写为 Arrow 文件（二进制），返回保存路径
            String arrowFilePath = saveChannelFArrowFile(deviceName, collectTime, dataSets);

            // 4. 构造 raw record 保存信息（表字段字段要求）
            Map<String, Object> rawRecord = buildRawRecord(originalFilePath, deviceId, deviceName, collectTime, arrowFilePath);

            // 5. 返回包含 rawRecord 与 channelMeta 的 Map
            Map<String, Object> result = new HashMap<>();
            result.put("rawRecord", rawRecord);
            result.put("channelMeta", channelMetaList);
            result.put("arrowFilePath", arrowFilePath);

            return result;

        } catch (Exception e) {
            log.error("解析文件并存储失败: {}", originalFilePath, e);
            throw new RuntimeException("文件处理失败", e);
        }
    }

    @Override
    public void appendFeatureValue(Path filePath, String timestamp, Object value) {
        Path actualFile = resolveActualFile(filePath, timestamp);

        try {
            // 1. 创建父目录（如不存在）
            Files.createDirectories(actualFile.getParent());

            // 2. 使用 LocalDateTime + ZoneId 解析毫秒时间
            LocalDateTime localTime = LocalDateTime.parse(timestamp, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            long epochMillis = localTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

            // 3. 转 double
            double val = value instanceof Number ? ((Number) value).doubleValue() : Double.NaN;

            // 4. 写入二进制（long + double，小端）
            ByteBuffer buffer = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
            buffer.putLong(epochMillis);
            buffer.putDouble(val);
            buffer.flip();

            // 5. 追加写入
            try (FileChannel channel = FileChannel.open(actualFile,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {
                channel.write(buffer);
            }

        } catch (IOException | DateTimeParseException e) {
            throw new RuntimeException("❌ 写入二进制特征值失败: " + actualFile, e);
        }
    }





    private Path resolveActualFile(Path featureDir, String timestamp) {
        // 假设 timestamp 为 ISO 字符串：2025-06-06T15:00:00
        String yearMonth = timestamp.substring(0, 7).replace("-", ""); // 202506
        String fileName = yearMonth + ".bin"; // 每月一个文件
        return featureDir.resolve(fileName);
    }
    private Path resolveFeatureFilePath(Path baseDir, LocalDateTime dateTime) {
        String ym = dateTime.format(DateTimeFormatter.ofPattern("yyyyMM"));
        return baseDir.resolve(ym + ".bin");
    }
    private Schema getOrInitFeatureSchema() {
        List<Field> fields = Arrays.asList(
                new Field("timestamp", FieldType.nullable(new ArrowType.Utf8()), null),
                new Field("value", FieldType.nullable(new ArrowType.FloatingPoint(FloatingPointPrecision.DOUBLE)), null)
        );
        return new Schema(fields);
    }


    private void writeFeatureRow(VectorSchemaRoot root, String timestamp, Object value, int index) {
        VarCharVector tsVector = (VarCharVector) root.getVector("timestamp");
        tsVector.setSafe(index, timestamp.getBytes(StandardCharsets.UTF_8));

        // 统一为 double 存储
        double doubleValue = value instanceof Number ? ((Number) value).doubleValue()
                : Double.parseDouble(value.toString());

        Float8Vector valVector = (Float8Vector) root.getVector("value");
        valVector.setSafe(index, doubleValue);
    }



    @Override
    public byte[] queryFeatureRangeAsArrow(Path baseDir, String startTimeStr, String endTimeStr) {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        BufferAllocator allocator = new RootAllocator(Long.MAX_VALUE);

        // 1. 定义 Arrow schema，timestamp 为 Int64（long 毫秒时间戳）
        Schema schema = new Schema(Arrays.asList(
                new Field("timestamp", FieldType.nullable(new ArrowType.Int(64, true)), null),
                new Field("value", FieldType.nullable(new ArrowType.FloatingPoint(FloatingPointPrecision.DOUBLE)), null)
        ));

        try (
                VectorSchemaRoot root = VectorSchemaRoot.create(schema, allocator);
                ArrowStreamWriter writer = new ArrowStreamWriter(root, null, Channels.newChannel(outputStream))
        ) {
            writer.start();

            // 2. 获取列向量
            BigIntVector tsVector = (BigIntVector) root.getVector("timestamp");
            Float8Vector valVector = (Float8Vector) root.getVector("value");

            final int[] rowIndex = {0};

            // 3. 解析时间范围
            LocalDateTime startTime = LocalDateTime.parse(startTimeStr, DateTimeFormatter.ISO_DATE_TIME);
            LocalDateTime endTime = LocalDateTime.parse(endTimeStr, DateTimeFormatter.ISO_DATE_TIME);

            // 4. 扫描 .bin 文件并填充数据
            scanBinaryFeatureFilesInRange(baseDir, startTime, endTime, (tsMillis, val) -> {
                tsVector.setSafe(rowIndex[0], tsMillis);
                valVector.setSafe(rowIndex[0], val);
                rowIndex[0]++;
            });

            // 5. 写入批次数据
            root.setRowCount(rowIndex[0]);
            writer.writeBatch();
            writer.end();

        } catch (Exception e) {
            throw new RuntimeException("⚠️ 构造 Arrow 响应失败", e);
        } finally {
            allocator.close();
        }

        return outputStream.toByteArray();
    }





    @Override
    public List<Map<String, Object>> queryFeatureRange(Path baseDir, String startTimeStr, String endTimeStr) {
        List<Map<String, Object>> results = new ArrayList<>();

        LocalDateTime startTime = LocalDateTime.parse(startTimeStr, DateTimeFormatter.ISO_DATE_TIME);
        LocalDateTime endTime = LocalDateTime.parse(endTimeStr, DateTimeFormatter.ISO_DATE_TIME);

        scanBinaryFeatureFilesInRange(baseDir, startTime, endTime, (timestamp, value) -> {
            Map<String, Object> record = new HashMap<>();
            record.put("timestamp", timestamp);
            record.put("value", value);
            results.add(record);
        });

        return results;
    }


    @FunctionalInterface
    private interface ArrowRowHandler {
        void handle(long timestampMillis, double value);
    }


    private void scanBinaryFeatureFilesInRange(Path baseDir,
                                               LocalDateTime startTime,
                                               LocalDateTime endTime,
                                               ArrowRowHandler handler) {
        int totalCount = 0;

        try {
            LocalDateTime cursor = startTime.withDayOfMonth(1);
            while (!cursor.isAfter(endTime)) {
                Path filePath = resolveFeatureFilePath(baseDir, cursor); // 仍可复用旧路径逻辑

                if (!Files.exists(filePath)) {
                    cursor = cursor.plusMonths(1);
                    continue;
                }

                try (FileChannel channel = FileChannel.open(filePath, StandardOpenOption.READ)) {
                    ByteBuffer buffer = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);

                    while (channel.read(buffer) == 16) {
                        buffer.flip();
                        long epochMillis = buffer.getLong();
                        double val = buffer.getDouble();
                        buffer.clear();

                        LocalDateTime tsTime = LocalDateTime.ofInstant(
                                Instant.ofEpochMilli(epochMillis), ZoneOffset.UTC);

                        if (!tsTime.isBefore(startTime) && !tsTime.isAfter(endTime)) {
                            handler.handle(epochMillis, val); // timestamp 为 long 类型
                            totalCount++;
                        }
                    }

                } catch (IOException e) {
                    log.warn("⚠️ 读取二进制特征文件失败: {}", filePath, e);
                }

                cursor = cursor.plusMonths(1);
            }

        } finally {
            log.info("📦 二进制特征数据处理完成，共处理记录条数：{}", totalCount);
        }
    }



    private boolean isTimestampInRange(String ts, LocalDateTime start, LocalDateTime end) {
        LocalDateTime time = LocalDateTime.parse(ts, DateTimeFormatter.ISO_DATE_TIME);
        return !time.isBefore(start) && !time.isAfter(end);
    }


    private List<Map<String, Object>> readArrowRecordsFromFile(Path filePath) {
        List<Map<String, Object>> records = new ArrayList<>();
        try (
                SeekableByteChannel channel = Files.newByteChannel(filePath);
                ArrowStreamReader reader = new ArrowStreamReader(Channels.newInputStream(channel), new RootAllocator())
        ) {
            while (reader.loadNextBatch()) {
                VectorSchemaRoot root = reader.getVectorSchemaRoot();
                VarCharVector tsVector = (VarCharVector) root.getVector("timestamp");
                Float8Vector valVector = (Float8Vector) root.getVector("value");

                int rowCount = root.getRowCount();
                for (int i = 0; i < rowCount; i++) {
                    Map<String, Object> row = new HashMap<>();
                    row.put("timestamp", new String(tsVector.get(i), StandardCharsets.UTF_8));
                    row.put("value", valVector.get(i));
                    records.add(row);
                }
            }
        } catch (Exception e) {
            log.warn("⚠️ 无法读取文件: {}", filePath, e);
        }
        return records;
    }



    private List<Map<String, Object>> extractChannelMeta(List<Map<String, Object>> dataSets) {
        return dataSets.stream()
                .filter(item -> "data".equalsIgnoreCase(String.valueOf(item.get("__type"))))
                .map(item -> {
                    Map<String, Object> channelInfo = new HashMap<>();
                    channelInfo.put("channel", item.get("channel"));
                    channelInfo.put("group", item.get("group"));
                    channelInfo.put("channel_alias", item.getOrDefault("alias", "")); // 如果有“别名”
                    return channelInfo;
                })
                .distinct()
                .collect(Collectors.toList());
    }

    private Map<String, Object> buildRawRecord(Path originalFilePath, String deviceId,String deviceName,
                                               LocalDateTime collectTime, String arrowFilePath) throws IOException {

        BigDecimal fileSizeMB = BigDecimal.valueOf(Files.size(originalFilePath))
                .divide(BigDecimal.valueOf(1024 * 1024), 2, RoundingMode.HALF_UP);
        Map<String, Object> record = new HashMap<>();
        record.put("device_id", deviceId);
        record.put("device_name", deviceName);
        record.put("file_name", originalFilePath.getFileName().toString());
        record.put("file_path", arrowFilePath);
        record.put("file_size", fileSizeMB);
        record.put("collect_time", collectTime.format(MYSQL_DATETIME_FORMAT));
        record.put("parse_status", "已解析");
        record.put("feature_count", 0); // 特征计算完成后更新
        record.put("work_situation", "未知"); // 可补充实际状态
        record.put("feature_snapshot", ""); // 后续补充
        record.put("remark", "");

        return record;
    }




    @Override
    public void appendFeatureFileByPath(String deviceId, String featureType, String year, List<Map<String, Object>> features) {

    }

    private static final List<DateTimeFormatter> SUPPORTED_TIME_FORMATS = Arrays.asList(
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss"),
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss"),
            DateTimeFormatter.ofPattern("yyyy_MM_dd_HH_mm_ss")
    );

    private LocalDateTime extractTimeFromFilename(String filename) {
        // 去除扩展名
        String baseName = filename;
        int dotIndex = filename.lastIndexOf(".");
        if (dotIndex > 0) {
            baseName = filename.substring(0, dotIndex);
        }

        // 正则匹配所有可能的时间片段
        Pattern timePattern = Pattern.compile("(\\d{4}[-_]?\\d{2}[-_]?\\d{2}[\\s_\\-]?\\d{2}[\\-_]?\\d{2}[\\-_]?\\d{2})");
        Matcher matcher = timePattern.matcher(baseName);

        if (matcher.find()) {
            String rawTime = matcher.group(1).replaceAll("_", "-").replaceAll("\\s+", " ");
            for (DateTimeFormatter formatter : SUPPORTED_TIME_FORMATS) {
                try {
                    return LocalDateTime.parse(rawTime, formatter);

                } catch (DateTimeParseException ignored) {}
            }
        }

        log.warn("文件名中未能提取有效时间，将使用当前系统时间: {}", filename);
        return LocalDateTime.now();
    }

    private String getDataRootPath() {
        if (dataRootPath == null) {
            DictDataRespDTO data = DictFrameworkUtils.parseDictDataFromCache(DIAGNOSIS_SYS_ROOT_CONFIG, PROCESS_DATA_DIR_CONFIG);
            dataRootPath = data.getValue();
        }
        return dataRootPath;
    }

    public Map<String, Object> extractDeviceMeta(Path originalFilePath, List<Map<String, Object>> dataSets, String sourceType) {
        // 1. 提取所有 meta 类型的数据项
        List<Map<String, Object>> metaItems = dataSets.stream()
                .filter(item -> "meta".equalsIgnoreCase(String.valueOf(item.get("__type"))))
                .collect(Collectors.toList());

        if (metaItems.isEmpty()) {
            log.warn("未找到类型为 'meta' 的数据项，dataSets内容: {}", dataSets);
            throw new IllegalStateException("数据集中未找到类型为 'meta' 的记录");
        }

        log.info("找到 {} 条 meta 数据项，将以 JSON 格式保留为 meta_json", metaItems.size());

        // 2. 提取采集时间（从文件名中解析）
        LocalDateTime collectTime = extractTimeFromFilename(originalFilePath.getFileName().toString());
        log.info("提取到采集时间 collect_time: {}", collectTime);

        // 3. 统计通道数量
        long channelCount = dataSets.stream()
                .filter(item -> "data".equalsIgnoreCase(String.valueOf(item.get("__type"))))
                .map(item -> {
                    String channel = String.valueOf(item.get("channel"));
                    String group = String.valueOf(item.get("group"));
                    return channel + "::" + group;  // 使用 "::" 拼接为复合键
                })
                .filter(key -> key != null && !key.isEmpty())
                .distinct()
                .count();

        log.info("根据 channel + group 唯一性统计通道数量: {}", channelCount);


        // 4. 提取设备名称（根据 sourceType 不同处理）


        String deviceName = String.valueOf(metaItems.stream()
                    .map(m -> m.get("device_name"))
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse("unknown"));


        // 5. 提取 device_id（默认取 meta 中的 data 字段）
        String deviceId = String.valueOf(metaItems.stream()
                .map(m -> m.get("device_id"))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse("unknown"));

        // 6. 构造返回 Map
        Map<String, Object> deviceMetaMap = new LinkedHashMap<>();
        deviceMetaMap.put("device_id", deviceId);
        deviceMetaMap.put("device_name", deviceName);
        deviceMetaMap.put("collect_time", collectTime);
        deviceMetaMap.put("channel_count", (int) channelCount);
        deviceMetaMap.put("source_type", sourceType);
        deviceMetaMap.put("raw_file", originalFilePath.getFileName().toString());
        deviceMetaMap.put("meta_json", JSON.toJSONString(metaItems));

        log.info("构建的设备元信息 Map: {}", deviceMetaMap);
        return deviceMetaMap;
    }


    private String saveChannelFArrowFile(String deviceName, LocalDateTime reportTime, List<Map<String, Object>> dataSets) throws IOException {
        String yearMonth = reportTime.format(YEAR_MONTH_FORMAT);
        String dateHour = reportTime.format(DATE_HOUR_FORMAT);

        for (Map<String, Object> data : dataSets) {
            // 只处理类型为 "data" 的记录
            Object type = data.get("__type");
            if (!"data".equalsIgnoreCase(String.valueOf(type))) {
                continue;
            }

            // 使用 channelName 替代 channel_id
            String channelName = String.valueOf(data.get("channel"));
            if (channelName == null || channelName.trim().isEmpty()) {
                log.warn("跳过无 channelName 的数据: {}", data);
                continue;
            }

            Path deviceChannelDir = Paths.get(
                    getDataRootPath(),
                    "raw",                        // 新增一级目录
                    "device_" + deviceName,
                    "channel_" + channelName,
                    yearMonth
            );
            Files.createDirectories(deviceChannelDir);

            Path arrowFilePath = deviceChannelDir.resolve(dateHour + ".arrow");

            // 包装为单条 List 写入
            saveArrowFile(Collections.singletonList(data), arrowFilePath);
        }

        return Paths.get(getDataRootPath(), "device_" + deviceName).toString();
    }




    private void saveArrowFile(List<Map<String, Object>> channelData, Path arrowFilePath) {
        try (BufferAllocator allocator = new RootAllocator();
             FileOutputStream fileOutputStream = new FileOutputStream(arrowFilePath.toFile());
             WritableByteChannel channel = Channels.newChannel(fileOutputStream)) {

            // 只保留 channelName 和 data 两个字段
            Field channelNameField = new Field("channelName", FieldType.nullable(new ArrowType.Utf8()), null);
            Field dataField = new Field("data", FieldType.nullable(new ArrowType.List()),
                    Collections.singletonList(
                            new Field("element", FieldType.nullable(new ArrowType.FloatingPoint(FloatingPointPrecision.DOUBLE)), null)
                    ));

            Schema schema = new Schema(Arrays.asList(channelNameField, dataField));

            try (VectorSchemaRoot root = VectorSchemaRoot.create(schema, allocator)) {
                int rowCount = channelData.size();
                root.setRowCount(rowCount);

                VarCharVector channelNameVector = (VarCharVector) root.getVector("channelName");
                ListVector dataVector = (ListVector) root.getVector("data");

                channelNameVector.allocateNew();
                dataVector.allocateNew();

                UnionListWriter listWriter = dataVector.getWriter();

                for (int i = 0; i < rowCount; i++) {
                    Map<String, Object> row = channelData.get(i);

                    // 写入 channelName
                    String channelName = String.valueOf(row.get("channelName"));
                    channelNameVector.setSafe(i, channelName.getBytes(StandardCharsets.UTF_8));

                    // 写入 data（float64 列表）
                    @SuppressWarnings("unchecked")
                    List<Number> dataList = (List<Number>) row.get("data");
                    listWriter.setPosition(i);
                    listWriter.startList();
                    if (dataList != null) {
                        for (Number num : dataList) {
                            listWriter.writeFloat8(num.doubleValue());
                        }
                    }
                    listWriter.endList();
                }

                channelNameVector.setValueCount(rowCount);
                dataVector.setValueCount(rowCount);

                try (ArrowFileWriter writer = new ArrowFileWriter(root, null, channel)) {
                    writer.start();
                    writer.writeBatch();
                    writer.end();
                }
            }

            log.info("✅ Arrow 文件写入完成: {}", arrowFilePath);

        } catch (Exception e) {
            log.error("❌ 写入 Arrow 文件失败: {}", arrowFilePath, e);
        }
    }



}
