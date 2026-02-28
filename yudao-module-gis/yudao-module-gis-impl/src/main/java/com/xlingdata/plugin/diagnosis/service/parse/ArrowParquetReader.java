package com.xlingdata.plugin.diagnosis.service.parse;

import lombok.extern.slf4j.Slf4j;
import org.apache.arrow.dataset.source.Dataset;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.memory.RootAllocator;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.FieldVector;
import org.apache.arrow.dataset.file.FileFormat;
import org.apache.arrow.dataset.file.FileSystemDatasetFactory;
import org.apache.arrow.dataset.jni.NativeMemoryPool;
import org.apache.arrow.dataset.scanner.ScanOptions;
import org.apache.arrow.dataset.scanner.Scanner;
import org.apache.arrow.vector.ipc.ArrowReader;

import java.io.File;
import java.util.*;

@Slf4j
public class ArrowParquetReader {

    public static List<Map<String, Object>> readParquetWithArrow(String parquetFilePath) throws Exception {
        List<Map<String, Object>> result = new ArrayList<>();

        File file = new File(parquetFilePath);
        if (!file.exists() || file.length() == 0) {
            log.warn("⚠️ Parquet 文件不存在或为空: {}", parquetFilePath);
            return result;
        }

        // 构造 Arrow 兼容路径：file:///C:/... 形式，正斜杠
        String correctedPath = file.getAbsolutePath().replace("\\", "/");
        if (!correctedPath.startsWith("/")) {
            correctedPath = "/" + correctedPath;
        }
        String arrowPath = "file://" + correctedPath;

        log.info("准备读取 Parquet 文件: {}", arrowPath);

        try (
                BufferAllocator allocator = new RootAllocator();
                FileSystemDatasetFactory factory = new FileSystemDatasetFactory(
                        allocator,
                        NativeMemoryPool.getDefault(),
                        FileFormat.PARQUET,
                        arrowPath
                );
                Dataset dataset = factory.finish();
                Scanner scanner = dataset.newScan(new ScanOptions(32768));
                ArrowReader reader = scanner.scanBatches()
        ) {
            int batchIndex = 0;

            while (reader.loadNextBatch()) {
                batchIndex++;
                VectorSchemaRoot root = reader.getVectorSchemaRoot();
                int rowCount = root.getRowCount();
                List<FieldVector> vectors = root.getFieldVectors();

                log.info("读取第 {} 个 batch，共 {} 行，列数: {}", batchIndex, rowCount, vectors.size());

                for (int i = 0; i < rowCount; i++) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (FieldVector vector : vectors) {
                        Object value = vector.getObject(i);
                        row.put(vector.getName(), value);
                    }
                    if (i == 0) {
                        log.debug("第1行示例数据: {}", row);
                    }
                    result.add(row);
                }
            }

        } catch (Exception ex) {
            log.error("Parquet Arrow 读取过程出错: {}", ex.getMessage(), ex);
            throw ex;
        }

        log.info("✅ 使用 Apache Arrow 成功读取 {} 条记录", result.size());
        return result;
    }

}
