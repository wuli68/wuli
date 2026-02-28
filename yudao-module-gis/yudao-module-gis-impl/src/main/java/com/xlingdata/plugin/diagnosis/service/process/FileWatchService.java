package com.xlingdata.plugin.diagnosis.service.process;

import cn.iocoder.yudao.framework.dict.core.dto.DictDataRespDTO;
import cn.iocoder.yudao.framework.dict.core.util.DictFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.*;
import java.util.concurrent.*;

import static com.xlingdata.plugin.diagnosis.common.contant.DiagnosisConfig.*;

@Slf4j
@Service
public class FileWatchService  implements ApplicationListener<ApplicationReadyEvent> {

    private WatchService watchService;
    private ExecutorService executorService;
    private ScheduledExecutorService scheduledExecutorService;
    private ExecutorService fileProcessorExecutor;
    private final BlockingQueue<Path> fileQueue = new LinkedBlockingQueue<>(1000);
    private final List<Future<?>> consumerFutures = new CopyOnWriteArrayList<>();
    private volatile boolean running = true;
    private Long tenantId = null;

    private final ConcurrentMap<Path, Long> pendingFiles = new ConcurrentHashMap<>();
    private final ConcurrentMap<Path, FileMeta> fileMetaCache = new ConcurrentHashMap<>();

    @Autowired
    private DevFileMainProcessService devFileMainProcessService;


    public void startWatcher() {
        try {
            executorService = Executors.newSingleThreadExecutor();
            executorService.submit(this::watchLoop);

            scheduledExecutorService = Executors.newSingleThreadScheduledExecutor();
            scheduledExecutorService.scheduleWithFixedDelay(this::checkPendingFiles, 1, 1, TimeUnit.SECONDS);

            fileProcessorExecutor = Executors.newFixedThreadPool(3);
            for (int i = 0; i < 3; i++) {
                Future<?> future = fileProcessorExecutor.submit(this::consumeFiles);
                consumerFutures.add(future);
            }

            scheduledExecutorService.scheduleWithFixedDelay(this::monitorConsumers, 10, 10, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.error("初始化文件监听失败", e);
        }
    }

    private void monitorConsumers() {
        for (int i = 0; i < consumerFutures.size(); i++) {
            Future<?> f = consumerFutures.get(i);
            if (f.isDone() || f.isCancelled()) {
                log.warn("⚠️ 消费者线程 {} 异常退出，正在重启...", i);
                Future<?> newFuture = fileProcessorExecutor.submit(this::consumeFiles);
                consumerFutures.set(i, newFuture);
                log.info("✅ 已重启消费者线程 {}", i);
            }
        }
    }

    private String resolveWatchDir() {
        try {
            DictDataRespDTO dictData = DictFrameworkUtils.parseDictDataFromCache(
                    DIAGNOSIS_SYS_ROOT_CONFIG, ORG_DATA_DIR_CONFIG);
            if (dictData != null && dictData.getValue() != null && !dictData.getValue().isEmpty()) {
                String configPath = dictData.getValue();
                File path = new File(configPath);
                if (path.exists() && path.isDirectory()) {
                    return configPath;
                } else {
                    log.warn("配置的路径 {} 不存在或不是目录，使用默认路径", configPath);
                }
            }
        } catch (Exception e) {
            log.warn("获取配置 RAW_DATA_DIR_CONFIG 异常", e);
        }
        return getDefaultWatchDir();
    }


    private String getDefaultWatchDir() {
        String osName = System.getProperty("os.name").toLowerCase();
        if (osName.contains("windows")) {
            return "C:\\TestWatch";
        } else {
            return "/home/twin/upload";
        }
    }


    private void watchLoop() {
        Path path = Paths.get(resolveWatchDir());

        log.info("文件监听服务启动, 目录: {}", path);

        try {
            watchService = FileSystems.getDefault().newWatchService();
            path.register(watchService,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY,
                    StandardWatchEventKinds.ENTRY_DELETE);

            while (running) {
                WatchKey key = watchService.take();
                for (WatchEvent<?> event : key.pollEvents()) {
                    WatchEvent.Kind<?> kind = event.kind();
                    Path changed = path.resolve((Path) event.context());

                    log.info("监听到事件: {}, 文件: {}", kind.name(), changed);
                    if (kind == StandardWatchEventKinds.ENTRY_CREATE ||
                            kind == StandardWatchEventKinds.ENTRY_MODIFY) {
                        pendingFiles.put(changed, System.currentTimeMillis());
                    } else if (kind == StandardWatchEventKinds.ENTRY_DELETE) {
                        pendingFiles.remove(changed);
                        fileMetaCache.remove(changed);
                    }
                }
                if (!key.reset()) {
                    log.warn("目录监听已失效");
                    break;
                }
            }
        } catch (Exception e) {
            log.error("监听线程异常", e);
        } finally {
            try {
                if (watchService != null) watchService.close();
            } catch (IOException ignored) {}
        }
    }

    public void checkPendingFiles() {
        long now = System.currentTimeMillis();
        for (Map.Entry<Path, Long> entry : pendingFiles.entrySet()) {
            Path filePath = entry.getKey();
            try {
                if (!Files.exists(filePath)) {
                    pendingFiles.remove(filePath);
                    fileMetaCache.remove(filePath);
                    continue;
                }

                long lastCheck = entry.getValue();
                FileMeta meta = getFileMeta(filePath);
                FileMeta oldMeta = fileMetaCache.get(filePath);

                if (oldMeta != null && meta.size == oldMeta.size &&
                        meta.lastModifiedTime.equals(oldMeta.lastModifiedTime)) {
                    log.info("文件稳定，加入队列: {}", filePath.getFileName());
                    boolean success = fileQueue.offer(filePath);
                    if (success) {
                        log.info("加入成功，队列大小: {}，剩余容量: {}", fileQueue.size(), fileQueue.remainingCapacity());
                    } else {
                        log.warn("⚠️ 队列已满，文件 {} 未加入", filePath.getFileName());
                    }
                    pendingFiles.remove(filePath);
                    fileMetaCache.remove(filePath);
                } else {
                    fileMetaCache.put(filePath, meta);
                    if (now - lastCheck > 10 * 60 * 1000) {
                        log.warn("文件长时间未稳定，跳过处理: {}", filePath);
                        pendingFiles.remove(filePath);
                        fileMetaCache.remove(filePath);
                    }
                }
            } catch (IOException e) {
                log.error("检查文件状态出错: {}", filePath, e);
                pendingFiles.remove(filePath);
                fileMetaCache.remove(filePath);
            }
        }
    }

    private void consumeFiles() {
        log.info("消费线程 {} 启动", Thread.currentThread().getName());
        while (running) {
            try {
                Path filePath = fileQueue.take();
                log.info("消费线程 {} 正在处理文件: {}", Thread.currentThread().getName(), filePath);
                processFile(filePath);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("消费线程异常: {}", Thread.currentThread().getName(), e);
            }
        }
        log.warn("消费线程 {} 退出", Thread.currentThread().getName());
    }

    public void processFile(Path filePath) {
        try {
            TenantContextHolder.setTenantId(getCurSystemTenantId());
            devFileMainProcessService.processFileAndPersist(filePath);
            TenantContextHolder.clear();
            log.info("文件处理完成: {}", filePath.getFileName());
        } catch (Exception e) {
            log.error("处理文件失败: {}", filePath, e);
        }
    }

    private FileMeta getFileMeta(Path path) throws IOException {
        long size = Files.size(path);
        FileTime time = Files.getLastModifiedTime(path);
        return new FileMeta(size, time);
    }

    private Long getCurSystemTenantId() {
        if (tenantId == null) {
            DictDataRespDTO data = DictFrameworkUtils.parseDictDataFromCache(DIAGNOSIS_SYS_ROOT_CONFIG, TENANT_ID_LABEL);
            tenantId = Long.valueOf(data.getValue());
        }
        return tenantId;
    }

    @PreDestroy
    public void stopWatcher() {
        running = false;

        if (executorService != null) executorService.shutdownNow();
        if (scheduledExecutorService != null) scheduledExecutorService.shutdownNow();
        if (fileProcessorExecutor != null) fileProcessorExecutor.shutdownNow();

        if (watchService != null) {
            try {
                watchService.close();
            } catch (IOException ignored) {}
        }

        log.info("文件监听服务已关闭");
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        startWatcher();
    }

    private static class FileMeta {
        long size;
        FileTime lastModifiedTime;
        FileMeta(long size, FileTime time) {
            this.size = size;
            this.lastModifiedTime = time;
        }
    }
}
