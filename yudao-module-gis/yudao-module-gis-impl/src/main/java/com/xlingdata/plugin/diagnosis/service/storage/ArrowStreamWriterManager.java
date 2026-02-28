package com.xlingdata.plugin.diagnosis.service.storage;


import lombok.extern.slf4j.Slf4j;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.memory.RootAllocator;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.ipc.ArrowStreamWriter;
import org.apache.arrow.vector.types.pojo.Schema;
import org.springframework.stereotype.Service;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.WritableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class ArrowStreamWriterManager {

    private final Map<Path, WriterHolder> writerMap = new ConcurrentHashMap<>();
    private final Map<Path, Long> lastWriteTimeMap = new ConcurrentHashMap<>();

    private static final long DEFAULT_IDLE_TIMEOUT_MILLIS = 30 * 60 * 1000; // 30 分钟

    public synchronized ArrowStreamWriter getOrCreateWriter(Path filePath, Schema schema) throws IOException {
        WriterHolder holder = writerMap.get(filePath);
        if (holder == null) {
            Files.createDirectories(filePath.getParent());

            FileOutputStream fos = new FileOutputStream(filePath.toFile(), true);
            WritableByteChannel channel = Channels.newChannel(fos);
            BufferAllocator allocator = new RootAllocator();
            VectorSchemaRoot root = VectorSchemaRoot.create(schema, allocator);
            ArrowStreamWriter writer = new ArrowStreamWriter(root, null, channel);
            writer.start();

            holder = new WriterHolder(writer, root, fos, allocator);
            writerMap.put(filePath, holder);
            lastWriteTimeMap.put(filePath, System.currentTimeMillis());

            log.info("✅ 新建 ArrowStreamWriter: {}", filePath);
        }
        return holder.writer;
    }

    public VectorSchemaRoot getRoot(Path filePath) {
        WriterHolder holder = writerMap.get(filePath);
        return holder != null ? holder.root : null;
    }

    public void markWriteTime(Path filePath) {
        lastWriteTimeMap.put(filePath, System.currentTimeMillis());
    }

    public synchronized void closeWriter(Path filePath) {
        WriterHolder holder = writerMap.remove(filePath);
        lastWriteTimeMap.remove(filePath);

        if (holder != null) {
            try {
                holder.writer.end();
                holder.writer.close();
                holder.root.close();
                holder.outputStream.close();
                holder.allocator.close();
                log.info("🧹 已关闭并清理 Writer: {}", filePath);
            } catch (IOException e) {
                log.warn("⚠️ 关闭 Writer 异常: {}", filePath, e);
            }
        }
    }

    public synchronized void closeAll() {
        for (Path path : new HashSet<>(writerMap.keySet())) {
            closeWriter(path);
        }
    }

    public synchronized void closeIdleWriters(long timeoutMillis) {
        long now = System.currentTimeMillis();
        for (Map.Entry<Path, Long> entry : new HashMap<>(lastWriteTimeMap).entrySet()) {
            if (now - entry.getValue() > timeoutMillis) {
                log.info("⏳ Writer 超过空闲时间，自动关闭: {}", entry.getKey());
                closeWriter(entry.getKey());
            }
        }
    }

    public void closeIdleWriters() {
        closeIdleWriters(DEFAULT_IDLE_TIMEOUT_MILLIS);
    }

    private static class WriterHolder {
        ArrowStreamWriter writer;
        VectorSchemaRoot root;
        FileOutputStream outputStream;
        BufferAllocator allocator;

        public WriterHolder(ArrowStreamWriter writer, VectorSchemaRoot root,
                            FileOutputStream outputStream, BufferAllocator allocator) {
            this.writer = writer;
            this.root = root;
            this.outputStream = outputStream;
            this.allocator = allocator;
        }
    }
}
