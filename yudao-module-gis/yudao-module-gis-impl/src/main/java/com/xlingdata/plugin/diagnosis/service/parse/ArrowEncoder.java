package com.xlingdata.plugin.diagnosis.service.parse;

import lombok.extern.slf4j.Slf4j;
import org.apache.arrow.vector.complex.ListVector;
import org.apache.arrow.vector.complex.impl.UnionListWriter;
import org.apache.arrow.vector.types.pojo.Field;
import org.apache.arrow.vector.types.pojo.FieldType;
import org.apache.arrow.vector.types.pojo.ArrowType;

import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.memory.RootAllocator;
import org.apache.arrow.vector.FieldVector;
import org.apache.arrow.vector.Float8Vector;
import org.apache.arrow.vector.VarCharVector;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.ipc.ArrowStreamWriter;
import org.apache.arrow.vector.types.FloatingPointPrecision;

import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Slf4j
@Component
public class ArrowEncoder {

    /**
     * 将每个通道的数据编码为 Arrow 二进制格式
     */
    /**
     * 将每个通道的数据编码为 Arrow 二进制格式
     */
    public Map<String, byte[]> encodeChannelData(Map<String, List<Map<String, Object>>> channelDataMap) {
        Map<String, byte[]> result = new HashMap<>();

        if (channelDataMap == null || channelDataMap.isEmpty()) {
            log.warn("输入的 channelDataMap 为空");
            return result;
        }

        for (Map.Entry<String, List<Map<String, Object>>> entry : channelDataMap.entrySet()) {
            String channelId = entry.getKey();
            List<Map<String, Object>> dataList = entry.getValue();

            if (dataList == null || dataList.isEmpty()) {
                log.warn("通道 [{}] 数据为空，跳过编码", channelId);
                continue;
            }

            try {
                Map<String, Object> first = dataList.get(0);
                Object raw = first.get("data");

                if (!(raw instanceof List<?>)) {
                    log.warn("通道 [{}] 的 data 字段不是 List 类型，跳过", channelId);
                    continue;
                }

                List<?> rawList = (List<?>) raw;

                // ✅ 安全转换为 List<Number>
                List<Number> numberList = new ArrayList<>(rawList.size());
                for (Object o : rawList) {
                    if (o instanceof Number) {
                        numberList.add((Number) o);
                    } else {
                        log.warn("通道 [{}] 含非数值项: {}", channelId, o);
                    }
                }

                if (numberList.isEmpty()) {
                    log.warn("通道 [{}] 无有效数值项，跳过", channelId);
                    continue;
                }

                byte[] arrow = encodeChannelValuesToArrowBytes(numberList);
                result.put(channelId, arrow);

            } catch (Exception e) {
                log.warn("通道 [{}] 编码失败，数据内容: {}", channelId, dataList, e);
            }
        }

        return result;
    }


    /**
     * 将 List<Map<String, Object>> 编码为 Arrow byte[]
     */
    private byte[] encodeToArrowBytes(List<Map<String, Object>> records) throws IOException {
        if (records == null || records.isEmpty()) return new byte[0];

        try (BufferAllocator allocator = new RootAllocator()) {
            Map<String, FieldVector> vectorMap = new LinkedHashMap<>();
            List<Field> fields = new ArrayList<>();

            // 分析字段类型（只看第一条记录）
            Map<String, Object> first = records.get(0);
            for (Map.Entry<String, Object> entry : first.entrySet()) {
                String field = entry.getKey();
                Object val = entry.getValue();

                FieldVector vector;
                Field arrowField;

                if (val instanceof Number) {
                    vector = new Float8Vector(field, allocator);
                    arrowField = new Field(field, FieldType.nullable(new ArrowType.FloatingPoint(FloatingPointPrecision.DOUBLE)), null);
                } else if (val instanceof String) {
                    vector = new VarCharVector(field, allocator);
                    arrowField = new Field(field, FieldType.nullable(new ArrowType.Utf8()), null);
                } else if (val instanceof List) {
                    // 支持 List<Double>
                    Field elementField = new Field("element", FieldType.nullable(new ArrowType.FloatingPoint(FloatingPointPrecision.DOUBLE)), null);
                    arrowField = new Field(
                            field,
                            FieldType.nullable(new ArrowType.List()),
                            Collections.singletonList(elementField)
                    );
                    vector = ListVector.empty(field, allocator);
                } else {
                    continue; // 不支持的类型跳过
                }

                vector.setInitialCapacity(records.size());
                vector.allocateNew();
                fields.add(arrowField);
                vectorMap.put(field, vector);
            }

            VectorSchemaRoot root = new VectorSchemaRoot(fields, new ArrayList<>(vectorMap.values()), records.size());

            // 填充数据
            for (int i = 0; i < records.size(); i++) {
                Map<String, Object> row = records.get(i);
                for (Map.Entry<String, Object> entry : row.entrySet()) {
                    String field = entry.getKey();
                    Object val = entry.getValue();
                    FieldVector vector = vectorMap.get(field);
                    if (vector == null) continue;

                    if (vector instanceof Float8Vector) {
                        ((Float8Vector) vector).setSafe(i, ((Number) val).doubleValue());
                    } else if (vector instanceof VarCharVector) {
                        byte[] bytes = val.toString().getBytes(StandardCharsets.UTF_8);
                        ((VarCharVector) vector).setSafe(i, bytes, 0, bytes.length);
                    } else if (vector instanceof ListVector && val instanceof List) {
                        UnionListWriter writer = ((ListVector) vector).getWriter();
                        writer.setPosition(i);
                        writer.startList();
                        for (Object d : (List<?>) val) {
                            if (d instanceof Number) {
                                writer.writeFloat8(((Number) d).doubleValue());
                            }
                        }
                        writer.endList();
                    }
                }
            }

            root.setRowCount(records.size());

            try (ByteArrayOutputStream out = new ByteArrayOutputStream();
                 ArrowStreamWriter writer = new ArrowStreamWriter(root, null, Channels.newChannel(out))) {
                writer.start();
                writer.writeBatch();
                writer.end();
                return out.toByteArray();
            } finally {
                for (FieldVector vector : vectorMap.values()) {
                    vector.close();
                }
                root.close();
            }
        }
    }

    public byte[] encodeChannelValuesToArrowBytes(List<? extends Number> values) throws IOException {
        try (BufferAllocator allocator = new RootAllocator();
             Float8Vector vector = new Float8Vector("value", allocator)) {

            vector.allocateNew(values.size());
            for (int i = 0; i < values.size(); i++) {
                Number n = values.get(i);
                if (n != null) {
                    vector.setSafe(i, n.doubleValue());
                } else {
                    vector.setNull(i);
                }
            }
            vector.setValueCount(values.size());

            List<FieldVector> vectors = Collections.singletonList(vector);
            List<Field> fields = Collections.singletonList(
                    new Field("value", FieldType.nullable(new ArrowType.FloatingPoint(FloatingPointPrecision.DOUBLE)), null)
            );

            try (VectorSchemaRoot root = new VectorSchemaRoot(fields, vectors, values.size());
                 ByteArrayOutputStream out = new ByteArrayOutputStream();
                 ArrowStreamWriter writer = new ArrowStreamWriter(root, null, Channels.newChannel(out))) {

                writer.start();
                writer.writeBatch();
                writer.end();

                return out.toByteArray();
            }
        }
    }






}
